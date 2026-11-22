package com.reviewbot.pipeline;

import com.reviewbot.analysis.AnalysisProvider;
import com.reviewbot.analysis.model.AnalysisRequest;
import com.reviewbot.analysis.model.AnalysisResult;
import com.reviewbot.analysis.model.RawFinding;
import com.reviewbot.diff.DiffChunk;
import com.reviewbot.diff.DiffChunker;
import com.reviewbot.diff.DiffFileFilter;
import com.reviewbot.diff.DiffParser;
import com.reviewbot.diff.model.FileDiff;
import com.reviewbot.diff.model.ParsedDiff;
import com.reviewbot.domain.FeedbackType;
import com.reviewbot.domain.Finding;
import com.reviewbot.domain.FindingRepository;
import com.reviewbot.domain.Job;
import com.reviewbot.domain.RepositoryEntity;
import com.reviewbot.domain.RepositoryEntityRepository;
import com.reviewbot.domain.Review;
import com.reviewbot.domain.ReviewRepository;
import com.reviewbot.domain.ReviewStatus;
import com.reviewbot.github.GitHubGateway;
import com.reviewbot.github.model.ReviewResult;
import com.reviewbot.publish.ReviewPublisher;
import com.reviewbot.validation.FindingValidator;
import com.reviewbot.validation.model.ValidatedFinding;
import com.reviewbot.validation.model.ValidationResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
@Primary
@RequiredArgsConstructor
@Slf4j
public class DefaultReviewPipeline implements ReviewPipeline {

    private final GitHubGateway gitHubGateway;
    private final DiffParser diffParser;
    private final DiffFileFilter diffFileFilter;
    private final DiffChunker diffChunker;
    private final AnalysisProvider analysisProvider;
    private final FindingValidator findingValidator;
    private final ReviewPublisher reviewPublisher;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final ReviewRepository reviewRepository;
    private final FindingRepository findingRepository;

    @Override
    @Transactional
    public void execute(Job job) {
        long startTime = System.currentTimeMillis();
        log.info("Starting review pipeline for job={}, repoId={}, pr=#{}, commit={}",
            job.getId(), job.getRepositoryId(), job.getPrNumber(), job.getHeadSha());

        RepositoryEntity repo = repositoryEntityRepository.findByGithubRepoId(job.getRepositoryId())
            .orElseThrow(() -> new IllegalStateException("Repository not registered for githubRepoId=" + job.getRepositoryId()));

        Optional<Review> existingReview = reviewRepository.findByRepositoryIdAndPrNumberAndCommitSha(
            repo.getId(), job.getPrNumber(), job.getHeadSha()
        );
        if (existingReview.isPresent() && existingReview.get().getStatus() == ReviewStatus.COMPLETED) {
            log.info("Review for repo={}, PR #{} at commit {} already completed. Skipping.",
                repo.getFullName(), job.getPrNumber(), job.getHeadSha());
            return;
        }

        Review review = existingReview.orElseGet(() -> Review.builder()
            .repository(repo)
            .prNumber(job.getPrNumber())
            .commitSha(job.getHeadSha())
            .status(ReviewStatus.RUNNING)
            .build());
        review.setStatus(ReviewStatus.RUNNING);
        review = reviewRepository.save(review);

        try {
            String rawDiff = gitHubGateway.fetchDiff(job.getInstallationId(), repo.getFullName(), job.getPrNumber());
            if (rawDiff == null || rawDiff.isBlank()) {
                completeReview(review, "No changes detected in pull request diff.", startTime, Collections.emptyList());
                return;
            }

            Optional<String> repoConfig = gitHubGateway.fetchRepositoryConfig(
                job.getInstallationId(), repo.getFullName(), job.getHeadSha()
            );

            ParsedDiff parsedDiff = diffParser.parse(rawDiff);
            List<FileDiff> eligibleFiles = diffFileFilter.filter(parsedDiff.getFiles(), Collections.emptyList());

            if (eligibleFiles.isEmpty()) {
                completeReview(review, "All changed files were ignored (lockfiles, generated assets, or binaries).",
                    startTime, Collections.emptyList());
                return;
            }

            List<DiffChunk> chunks = diffChunker.chunk(eligibleFiles);
            List<RawFinding> allFindings = new ArrayList<>();
            List<String> chunkSummaries = new ArrayList<>();

            for (DiffChunk chunk : chunks) {
                AnalysisRequest request = AnalysisRequest.builder()
                    .chunk(chunk)
                    .repoFullName(repo.getFullName())
                    .prNumber(job.getPrNumber())
                    .repoConfigYaml(repoConfig.orElse(null))
                    .build();

                AnalysisResult result = analysisProvider.analyzeChunk(request);
                if (result.getSummary() != null) {
                    chunkSummaries.add(result.getSummary());
                }
                if (result.getFindings() != null) {
                    allFindings.addAll(result.getFindings());
                }
            }

            ValidationResult validationResult = findingValidator.validate(allFindings, parsedDiff, 10);

            ReviewResult reviewResult = reviewPublisher.publishReview(
                job.getInstallationId(),
                repo.getFullName(),
                job.getPrNumber(),
                job.getHeadSha(),
                chunkSummaries,
                validationResult
            );

            String finalSummary = reviewPublisher.buildReviewSummary(chunkSummaries, validationResult);
            completeReview(review, finalSummary, startTime, validationResult.getInlineFindings());

            log.info("Review completed successfully for job={}, reviewId={}, url={}",
                job.getId(), reviewResult.getId(), reviewResult.getHtmlUrl());

        } catch (Exception e) {
            review.setStatus(ReviewStatus.FAILED);
            review.setSummary("Review pipeline failed: " + e.getMessage());
            reviewRepository.save(review);
            throw e;
        }
    }

    private void completeReview(Review review, String summary, long startTime, List<ValidatedFinding> findings) {
        review.setStatus(ReviewStatus.COMPLETED);
        review.setSummary(summary);
        review.setDurationMs((int) (System.currentTimeMillis() - startTime));
        review.setCompletedAt(Instant.now());
        Review savedReview = reviewRepository.save(review);

        if (findings != null) {
            for (ValidatedFinding vf : findings) {
                RawFinding rf = vf.getRawFinding();
                Finding entity = Finding.builder()
                    .review(savedReview)
                    .filePath(rf.getFilePath())
                    .lineNumber(rf.getLineNumber() != null ? rf.getLineNumber() : 0)
                    .severity(rf.getSeverity())
                    .category(rf.getCategory())
                    .confidence(rf.getConfidence() != null ? rf.getConfidence() : 1.0f)
                    .message(rf.getMessage())
                    .suggestion(rf.getSuggestion())
                    .posted(vf.isCanPostInline())
                    .feedback(FeedbackType.NONE)
                    .build();
                findingRepository.save(entity);
            }
        }
    }
}
