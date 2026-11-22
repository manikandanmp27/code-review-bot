package com.reviewbot.pipeline;

import com.reviewbot.analysis.AnalysisProvider;
import com.reviewbot.analysis.model.AnalysisRequest;
import com.reviewbot.analysis.model.AnalysisResult;
import com.reviewbot.analysis.model.RawFinding;
import com.reviewbot.diff.DiffChunker;
import com.reviewbot.diff.DiffFileFilter;
import com.reviewbot.diff.DiffParser;
import com.reviewbot.domain.Finding;
import com.reviewbot.domain.FindingCategory;
import com.reviewbot.domain.FindingRepository;
import com.reviewbot.domain.FindingSeverity;
import com.reviewbot.domain.Job;
import com.reviewbot.domain.JobStatus;
import com.reviewbot.domain.RepositoryEntity;
import com.reviewbot.domain.RepositoryEntityRepository;
import com.reviewbot.domain.Review;
import com.reviewbot.domain.ReviewRepository;
import com.reviewbot.domain.ReviewStatus;
import com.reviewbot.github.GitHubGateway;
import com.reviewbot.github.model.ReviewResult;
import com.reviewbot.publish.ReviewPublisher;
import com.reviewbot.validation.FindingValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DefaultReviewPipelineTest {

    @Mock
    private GitHubGateway gitHubGateway;

    @Mock
    private AnalysisProvider analysisProvider;

    @Mock
    private RepositoryEntityRepository repositoryEntityRepository;

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private FindingRepository findingRepository;

    private DefaultReviewPipeline pipeline;

    @BeforeEach
    void setUp() {
        DiffParser diffParser = new DiffParser();
        DiffFileFilter diffFileFilter = new DiffFileFilter();
        DiffChunker diffChunker = new DiffChunker();
        FindingValidator findingValidator = new FindingValidator();
        ReviewPublisher reviewPublisher = new ReviewPublisher(gitHubGateway);

        pipeline = new DefaultReviewPipeline(
            gitHubGateway,
            diffParser,
            diffFileFilter,
            diffChunker,
            analysisProvider,
            findingValidator,
            reviewPublisher,
            repositoryEntityRepository,
            reviewRepository,
            findingRepository
        );
    }

    @Test
    void shouldExecuteFullReviewPipelineSuccessfully() {
        Job job = Job.builder()
            .id(1L)
            .installationId(100L)
            .repositoryId(200L)
            .prNumber(5)
            .headSha("headSha123")
            .status(JobStatus.PROCESSING)
            .build();

        RepositoryEntity repo = RepositoryEntity.builder()
            .id(10L)
            .githubRepoId(200L)
            .fullName("owner/sample-repo")
            .build();

        String rawDiff = """
            diff --git a/src/App.java b/src/App.java
            --- a/src/App.java
            +++ b/src/App.java
            @@ -1,2 +1,3 @@
             package com.example;
            +int x = 0;
            """;

        when(repositoryEntityRepository.findByGithubRepoId(200L)).thenReturn(Optional.of(repo));
        when(reviewRepository.findByRepositoryIdAndPrNumberAndCommitSha(10L, 5, "headSha123"))
            .thenReturn(Optional.empty());
        when(reviewRepository.save(any(Review.class))).thenAnswer(i -> {
            Review r = i.getArgument(0);
            if (r.getId() == null) r.setId(50L);
            return r;
        });

        when(gitHubGateway.fetchDiff(100L, "owner/sample-repo", 5)).thenReturn(rawDiff);
        when(gitHubGateway.fetchRepositoryConfig(100L, "owner/sample-repo", "headSha123"))
            .thenReturn(Optional.empty());

        RawFinding rawFinding = RawFinding.builder()
            .filePath("src/App.java")
            .lineNumber(2)
            .severity(FindingSeverity.HIGH)
            .category(FindingCategory.BUG)
            .confidence(0.95f)
            .message("Unused variable x")
            .build();

        when(analysisProvider.analyzeChunk(any(AnalysisRequest.class))).thenReturn(
            AnalysisResult.builder()
                .summary("Code changes analyzed")
                .findings(List.of(rawFinding))
                .build()
        );

        when(gitHubGateway.postReview(eq(100L), eq("owner/sample-repo"), eq(5), any())).thenReturn(
            ReviewResult.builder()
                .id(777L)
                .htmlUrl("https://github.com/owner/sample-repo/pull/5#review-777")
                .state("COMMENTED")
                .submittedAt(Instant.now())
                .build()
        );

        pipeline.execute(job);

        verify(gitHubGateway).postReview(eq(100L), eq("owner/sample-repo"), eq(5), any());
        verify(findingRepository).save(any(Finding.class));
    }
}
