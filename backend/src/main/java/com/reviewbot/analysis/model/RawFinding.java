package com.reviewbot.analysis.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.reviewbot.domain.FindingCategory;
import com.reviewbot.domain.FindingSeverity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class RawFinding {

    @JsonProperty("file_path")
    private String filePath;

    @JsonProperty("line_number")
    private Integer lineNumber;

    private FindingSeverity severity;
    private FindingCategory category;

    @Builder.Default
    private Float confidence = 1.0f;

    private String message;
    private String evidence;
    private String suggestion;
}
