package com.reviewbot.validation.model;

import com.reviewbot.analysis.model.RawFinding;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class ValidatedFinding {
    RawFinding rawFinding;
    Integer diffPosition;
    boolean canPostInline;
    String validationReason;
}
