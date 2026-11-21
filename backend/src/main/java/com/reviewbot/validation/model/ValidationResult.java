package com.reviewbot.validation.model;

import com.reviewbot.analysis.model.RawFinding;
import lombok.Builder;
import lombok.Value;

import java.util.Collections;
import java.util.List;

@Value
@Builder
public class ValidationResult {
    @Builder.Default
    List<ValidatedFinding> inlineFindings = Collections.emptyList();

    @Builder.Default
    List<ValidatedFinding> summaryFindings = Collections.emptyList();

    @Builder.Default
    List<RawFinding> droppedFindings = Collections.emptyList();

    public int getTotalValidCount() {
        return inlineFindings.size() + summaryFindings.size();
    }
}
