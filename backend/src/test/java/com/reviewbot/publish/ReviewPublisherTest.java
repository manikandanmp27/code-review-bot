package com.reviewbot.publish;

import com.reviewbot.analysis.model.RawFinding;
import com.reviewbot.domain.FindingCategory;
import com.reviewbot.domain.FindingSeverity;
import com.reviewbot.github.GitHubGateway;
import com.reviewbot.github.model.ReviewResult;
import com.reviewbot.github.model.ReviewSubmission;
import com.reviewbot.validation.model.ValidatedFinding;
import com.reviewbot.validation.model.ValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewPublisherTest {

    @Mock
    private GitHubGateway gitHubGateway;

    private ReviewPublisher reviewPublisher;

    @BeforeEach
    void setUp() {
        reviewPublisher = new ReviewPublisher(gitHubGateway);
    }

    @Test
    void shouldFormatAndSubmitReviewWithInlineAndSummaryFindings() {
        RawFinding inlineFinding = RawFinding.builder()
            .filePath("src/App.java")
            .lineNumber(42)
            .severity(FindingSeverity.CRITICAL)
            .category(FindingCategory.SECURITY)
            .message("Potential SQL injection")
            .suggestion("usePreparedStatement();")
            .build();

        ValidatedFinding inlineVf = ValidatedFinding.builder()
            .rawFinding(inlineFinding)
            .diffPosition(12)
            .canPostInline(true)
            .build();

        RawFinding summaryFinding = RawFinding.builder()
            .filePath("src/Config.java")
            .lineNumber(1)
            .severity(FindingSeverity.LOW)
            .category(FindingCategory.READABILITY)
            .message("Consider adding comments")
            .build();

        ValidatedFinding summaryVf = ValidatedFinding.builder()
            .rawFinding(summaryFinding)
            .canPostInline(false)
            .build();

        ValidationResult validationResult = ValidationResult.builder()
            .inlineFindings(List.of(inlineVf))
            .summaryFindings(List.of(summaryVf))
            .build();

        ReviewResult expectedResult = ReviewResult.builder()
            .id(101L)
            .htmlUrl("https://github.com/owner/repo/pull/1#review-101")
            .state("COMMENTED")
            .submittedAt(Instant.now())
            .build();

        when(gitHubGateway.postReview(eq(123L), eq("owner/repo"), eq(1), any(ReviewSubmission.class)))
            .thenReturn(expectedResult);

        ReviewResult actualResult = reviewPublisher.publishReview(
            123L, "owner/repo", 1, "sha123", List.of("Chunk 1 looks good"), validationResult
        );

        assertNotNull(actualResult);
        assertEquals(101L, actualResult.getId());

        ArgumentCaptor<ReviewSubmission> captor = ArgumentCaptor.forClass(ReviewSubmission.class);
        verify(gitHubGateway).postReview(eq(123L), eq("owner/repo"), eq(1), captor.capture());

        ReviewSubmission submission = captor.getValue();
        assertEquals("sha123", submission.getCommitSha());
        assertEquals("COMMENT", submission.getEvent());
        assertEquals(1, submission.getComments().size());

        // Verify inline comment structure
        assertEquals("src/App.java", submission.getComments().get(0).getPath());
        assertEquals(12, submission.getComments().get(0).getPosition());
        assertTrue(submission.getComments().get(0).getBody().contains("CRITICAL BUG"));
        assertTrue(submission.getComments().get(0).getBody().contains("```suggestion"));

        // Verify overall PR summary structure
        assertTrue(submission.getBody().contains("Chunk 1 looks good"));
        assertTrue(submission.getBody().contains("Inline Comments Posted: 1"));
        assertTrue(submission.getBody().contains("General / Out-of-Diff Notices: 1"));
        assertTrue(submission.getBody().contains("src/Config.java"));
    }
}
