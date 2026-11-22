package com.reviewbot.publish;

import com.reviewbot.analysis.model.RawFinding;
import com.reviewbot.github.GitHubGateway;
import com.reviewbot.github.model.ReviewCommentSubmission;
import com.reviewbot.github.model.ReviewResult;
import com.reviewbot.github.model.ReviewSubmission;
import com.reviewbot.validation.model.ValidatedFinding;
import com.reviewbot.validation.model.ValidationResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class ReviewPublisher {

    private final GitHubGateway gitHubGateway;

    public ReviewResult publishReview(
        Long installationId,
        String repoFullName,
        Integer prNumber,
        String headSha,
        List<String> chunkSummaries,
        ValidationResult validationResult
    ) {
        String summaryMarkdown = buildReviewSummary(chunkSummaries, validationResult);

        List<ReviewCommentSubmission> inlineComments = new ArrayList<>();
        for (ValidatedFinding vf : validationResult.getInlineFindings()) {
            if (vf.isCanPostInline() && vf.getDiffPosition() != null) {
                inlineComments.add(ReviewCommentSubmission.builder()
                    .path(vf.getRawFinding().getFilePath())
                    .position(vf.getDiffPosition())
                    .body(formatCommentBody(vf.getRawFinding()))
                    .build());
            }
        }

        ReviewSubmission submission = ReviewSubmission.builder()
            .commitSha(headSha)
            .body(summaryMarkdown)
            .event("COMMENT")
            .comments(inlineComments)
            .build();

        log.info("Submitting review to {} #{} (commit={}, inlineComments={}, summaryComments={})",
            repoFullName, prNumber, headSha, inlineComments.size(), validationResult.getSummaryFindings().size());

        return gitHubGateway.postReview(installationId, repoFullName, prNumber, submission);
    }

    public String buildReviewSummary(List<String> chunkSummaries, ValidationResult validationResult) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 🤖 AI Code Review Summary\n\n");

        if (chunkSummaries != null && !chunkSummaries.isEmpty()) {
            for (String s : chunkSummaries) {
                if (s != null && !s.isBlank()) {
                    sb.append(s.trim()).append(" ");
                }
            }
            sb.append("\n\n");
        } else {
            sb.append("Review completed.\n\n");
        }

        sb.append("### 📊 Findings Overview\n");
        sb.append("- **Inline Comments Posted**: ").append(validationResult.getInlineFindings().size()).append("\n");
        sb.append("- **General / Out-of-Diff Notices**: ").append(validationResult.getSummaryFindings().size()).append("\n");

        if (!validationResult.getSummaryFindings().isEmpty()) {
            sb.append("\n### 📌 General Observations & Suggestions\n");
            for (ValidatedFinding sf : validationResult.getSummaryFindings()) {
                RawFinding rf = sf.getRawFinding();
                sb.append("- **[").append(rf.getSeverity()).append("]** `")
                  .append(rf.getFilePath())
                  .append(rf.getLineNumber() != null ? ":" + rf.getLineNumber() : "")
                  .append("`: ")
                  .append(rf.getMessage())
                  .append("\n");

                if (rf.getSuggestion() != null && !rf.getSuggestion().isBlank()) {
                    sb.append("  > _Recommendation_: ").append(rf.getSuggestion().replace("\n", " ")).append("\n");
                }
            }
        }

        sb.append("\n---\n*Feedback or questions? React with 👍/👎 or reply directly to inline comments.*");
        return sb.toString();
    }

    public String formatCommentBody(RawFinding finding) {
        StringBuilder sb = new StringBuilder();
        String emoji = switch (finding.getSeverity() != null ? finding.getSeverity() : com.reviewbot.domain.FindingSeverity.INFO) {
            case CRITICAL -> "🚨 **CRITICAL BUG**";
            case HIGH -> "⚠️ **HIGH ISSUE**";
            case MEDIUM -> "⚡ **MEDIUM CONCERN**";
            case LOW -> "ℹ️ **LOW PRIORITY**";
            case INFO -> "💡 **NOTE**";
        };

        sb.append(emoji).append(" (").append(finding.getCategory()).append(")\n\n");
        sb.append(finding.getMessage()).append("\n\n");

        if (finding.getSuggestion() != null && !finding.getSuggestion().isBlank()) {
            sb.append("```suggestion\n")
              .append(finding.getSuggestion())
              .append("\n```\n");
        }

        return sb.toString();
    }
}
