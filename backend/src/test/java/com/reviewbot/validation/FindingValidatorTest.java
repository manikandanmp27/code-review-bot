package com.reviewbot.validation;

import com.reviewbot.analysis.model.RawFinding;
import com.reviewbot.diff.model.ChangeType;
import com.reviewbot.diff.model.DiffHunk;
import com.reviewbot.diff.model.DiffLine;
import com.reviewbot.diff.model.DiffLineType;
import com.reviewbot.diff.model.FileDiff;
import com.reviewbot.diff.model.ParsedDiff;
import com.reviewbot.domain.FindingCategory;
import com.reviewbot.domain.FindingSeverity;
import com.reviewbot.validation.model.ValidatedFinding;
import com.reviewbot.validation.model.ValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FindingValidatorTest {

    private FindingValidator validator;
    private ParsedDiff parsedDiff;

    @BeforeEach
    void setUp() {
        validator = new FindingValidator();

        DiffLine line10 = DiffLine.builder()
            .type(DiffLineType.ADDED)
            .content("int x = 10;")
            .newLineNumber(10)
            .diffPosition(1)
            .build();

        DiffLine line11 = DiffLine.builder()
            .type(DiffLineType.ADDED)
            .content("int y = 20;")
            .newLineNumber(11)
            .diffPosition(2)
            .build();

        DiffHunk hunk = DiffHunk.builder()
            .oldStart(10)
            .oldLength(0)
            .newStart(10)
            .newLength(2)
            .header("@@ -10,0 +10,2 @@")
            .lines(List.of(line10, line11))
            .build();

        FileDiff file = FileDiff.builder()
            .newPath("src/App.java")
            .changeType(ChangeType.MODIFIED)
            .hunks(List.of(hunk))
            .build();

        parsedDiff = ParsedDiff.builder().files(List.of(file)).build();
    }

    @Test
    void shouldDropFindingsBelowConfidenceThreshold() {
        RawFinding lowConf = RawFinding.builder()
            .filePath("src/App.java")
            .lineNumber(10)
            .confidence(0.4f)
            .severity(FindingSeverity.LOW)
            .build();

        ValidationResult result = validator.validate(List.of(lowConf), parsedDiff, 10, 0.65f);
        assertEquals(0, result.getInlineFindings().size());
        assertEquals(1, result.getDroppedFindings().size());
    }

    @Test
    void shouldDropHallucinatedFiles() {
        RawFinding fakeFile = RawFinding.builder()
            .filePath("src/NonExistent.java")
            .lineNumber(5)
            .confidence(0.9f)
            .severity(FindingSeverity.HIGH)
            .build();

        ValidationResult result = validator.validate(List.of(fakeFile), parsedDiff, 10);
        assertEquals(0, result.getInlineFindings().size());
        assertEquals(1, result.getDroppedFindings().size());
    }

    @Test
    void shouldMapValidLineToDiffPositionForInlineComment() {
        RawFinding validFinding = RawFinding.builder()
            .filePath("src/App.java")
            .lineNumber(10)
            .confidence(0.9f)
            .severity(FindingSeverity.CRITICAL)
            .category(FindingCategory.BUG)
            .message("Critical logic error")
            .build();

        ValidationResult result = validator.validate(List.of(validFinding), parsedDiff, 10);
        assertEquals(1, result.getInlineFindings().size());
        ValidatedFinding vf = result.getInlineFindings().get(0);
        assertTrue(vf.isCanPostInline());
        assertEquals(1, vf.getDiffPosition());
    }

    @Test
    void shouldMoveFindingToSummaryIfLineNotWithinDiffHunks() {
        RawFinding lineOutsideDiff = RawFinding.builder()
            .filePath("src/App.java")
            .lineNumber(99) // Line 99 is not in the hunk (10-11)
            .confidence(0.9f)
            .severity(FindingSeverity.MEDIUM)
            .category(FindingCategory.SUGGESTION)
            .message("General improvement")
            .build();

        ValidationResult result = validator.validate(List.of(lineOutsideDiff), parsedDiff, 10);
        assertEquals(0, result.getInlineFindings().size());
        assertEquals(1, result.getSummaryFindings().size());
        assertFalse(result.getSummaryFindings().get(0).isCanPostInline());
    }

    @Test
    void shouldDeduplicateIdenticalFindings() {
        RawFinding f1 = RawFinding.builder()
            .filePath("src/App.java")
            .lineNumber(10)
            .category(FindingCategory.BUG)
            .message("duplicate issue")
            .confidence(0.9f)
            .build();

        RawFinding f2 = RawFinding.builder()
            .filePath("src/App.java")
            .lineNumber(10)
            .category(FindingCategory.BUG)
            .message("duplicate issue")
            .confidence(0.85f)
            .build();

        ValidationResult result = validator.validate(List.of(f1, f2), parsedDiff, 10);
        assertEquals(1, result.getInlineFindings().size());
        assertEquals(1, result.getDroppedFindings().size());
    }

    @Test
    void shouldRankBySeverityAndCapAtMaxComments() {
        RawFinding info = RawFinding.builder()
            .filePath("src/App.java").lineNumber(10).severity(FindingSeverity.INFO).confidence(0.99f).build();
        RawFinding critical = RawFinding.builder()
            .filePath("src/App.java").lineNumber(11).severity(FindingSeverity.CRITICAL).confidence(0.80f).build();

        // Limit to 1 comment
        ValidationResult result = validator.validate(List.of(info, critical), parsedDiff, 1);

        assertEquals(1, result.getInlineFindings().size());
        // Critical must be picked over Info even if Info had higher confidence
        assertEquals(FindingSeverity.CRITICAL, result.getInlineFindings().get(0).getRawFinding().getSeverity());

        // The capped INFO finding is preserved in the summary findings list
        assertEquals(1, result.getSummaryFindings().size());
        assertEquals(FindingSeverity.INFO, result.getSummaryFindings().get(0).getRawFinding().getSeverity());
    }
}
