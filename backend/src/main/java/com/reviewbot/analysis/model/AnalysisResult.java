package com.reviewbot.analysis.model;

import lombok.Builder;
import lombok.Value;

import java.util.Collections;
import java.util.List;

@Value
@Builder
public class AnalysisResult {
    String summary;
    @Builder.Default
    List<RawFinding> findings = Collections.emptyList();
    String rawResponse;
}
