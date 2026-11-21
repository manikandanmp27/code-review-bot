package com.reviewbot.analysis.model;

import com.reviewbot.diff.DiffChunk;
import lombok.Builder;
import lombok.Value;

import java.util.Optional;

@Value
@Builder
public class AnalysisRequest {
    DiffChunk chunk;
    String repoFullName;
    Integer prNumber;
    String repoConfigYaml;
    @Builder.Default
    String strictness = "balanced";
}
