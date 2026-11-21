package com.reviewbot.validation;

import com.reviewbot.analysis.model.RawFinding;
import com.reviewbot.diff.model.FileDiff;
import com.reviewbot.diff.model.ParsedDiff;
import com.reviewbot.domain.FindingSeverity;
import com.reviewbot.validation.model.ValidatedFinding;
import com.reviewbot.validation.model.ValidationResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Component
public class FindingValidator {

    private static final float DEFAULT_CONFIDENCE_THRESHOLD = 0.65f;

    @Value("${app.review.max-comments:10}")
    private int defaultMaxComments = 10;

    public ValidationResult validate(List<RawFinding> rawFindings, ParsedDiff parsedDiff, int maxComments) {
        return validate(rawFindings, parsedDiff, maxComments, DEFAULT_CONFIDENCE_THRESHOLD);
    }

    public ValidationResult validate(
        List<RawFinding> rawFindings,
        ParsedDiff parsedDiff,
        int maxComments,
        float confidenceThreshold
    ) {
        if (rawFindings == null || rawFindings.isEmpty()) {
            return ValidationResult.builder().build();
        }

        List<ValidatedFinding> candidates = new ArrayList<>();
        List<RawFinding> dropped = new ArrayList<>();
        Set<String> seenFingerprints = new HashSet<>();

        for (RawFinding finding : rawFindings) {
            // 1. Confidence threshold check
            if (finding.getConfidence() != null && finding.getConfidence() < confidenceThreshold) {
                dropped.add(finding);
                continue;
            }

            // 2. File existence check (hallucination filter)
            String path = finding.getFilePath();
            Optional<FileDiff> fileDiffOpt = parsedDiff.getFile(path);
            if (fileDiffOpt.isEmpty()) {
                dropped.add(finding);
                continue;
            }

            FileDiff fileDiff = fileDiffOpt.get();

            // 3. Deduplication check
            String fingerprint = generateFingerprint(finding);
            if (!seenFingerprints.add(fingerprint)) {
                dropped.add(finding);
                continue;
            }

            // 4. Line position lookup in diff
            Integer lineNumber = finding.getLineNumber();
            if (lineNumber == null) {
                candidates.add(ValidatedFinding.builder()
                    .rawFinding(finding)
                    .diffPosition(null)
                    .canPostInline(false)
                    .validationReason("NO_LINE_NUMBER")
                    .build());
                continue;
            }

            Optional<Integer> diffPos = fileDiff.getDiffPositionForNewLine(lineNumber);
            if (diffPos.isPresent()) {
                candidates.add(ValidatedFinding.builder()
                    .rawFinding(finding)
                    .diffPosition(diffPos.get())
                    .canPostInline(true)
                    .validationReason("VALID_INLINE")
                    .build());
            } else {
                // Line exists in the file conceptually, but not within the touched PR diff hunks
                candidates.add(ValidatedFinding.builder()
                    .rawFinding(finding)
                    .diffPosition(null)
                    .canPostInline(false)
                    .validationReason("LINE_NOT_IN_DIFF_HUNKS")
                    .build());
            }
        }

        // 5. Ranking and Capping
        // Sort inline findings by Severity (CRITICAL > HIGH > MEDIUM > LOW > INFO) then Confidence descending
        List<ValidatedFinding> inlineEligible = new ArrayList<>();
        List<ValidatedFinding> summaryOnly = new ArrayList<>();

        for (ValidatedFinding vf : candidates) {
            if (vf.isCanPostInline()) {
                inlineEligible.add(vf);
            } else {
                summaryOnly.add(vf);
            }
        }

        inlineEligible.sort(Comparator
            .comparingInt((ValidatedFinding vf) -> severityWeight(vf.getRawFinding().getSeverity()))
            .thenComparing((ValidatedFinding vf) -> vf.getRawFinding().getConfidence(), Comparator.nullsLast(Comparator.reverseOrder()))
        );

        List<ValidatedFinding> inlineFinal = new ArrayList<>();
        int effectiveLimit = maxComments > 0 ? maxComments : defaultMaxComments;

        for (int i = 0; i < inlineEligible.size(); i++) {
            if (i < effectiveLimit) {
                inlineFinal.add(inlineEligible.get(i));
            } else {
                // Excess findings capped from inline comments are preserved in the PR summary
                ValidatedFinding overflow = ValidatedFinding.builder()
                    .rawFinding(inlineEligible.get(i).getRawFinding())
                    .diffPosition(null)
                    .canPostInline(false)
                    .validationReason("CAPPED_BY_MAX_COMMENTS")
                    .build();
                summaryOnly.add(overflow);
            }
        }

        return ValidationResult.builder()
            .inlineFindings(inlineFinal)
            .summaryFindings(summaryOnly)
            .droppedFindings(dropped)
            .build();
    }

    private String generateFingerprint(RawFinding finding) {
        return (finding.getFilePath() != null ? finding.getFilePath() : "") + ":" +
            finding.getLineNumber() + ":" +
            finding.getCategory() + ":" +
            (finding.getMessage() != null ? finding.getMessage().trim().toLowerCase() : "");
    }

    private int severityWeight(FindingSeverity severity) {
        if (severity == null) {
            return 5;
        }
        return switch (severity) {
            case CRITICAL -> 0;
            case HIGH -> 1;
            case MEDIUM -> 2;
            case LOW -> 3;
            case INFO -> 4;
        };
    }
}
