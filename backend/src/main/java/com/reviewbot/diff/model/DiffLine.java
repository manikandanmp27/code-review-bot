package com.reviewbot.diff.model;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class DiffLine {
    DiffLineType type;
    String content;
    Integer oldLineNumber;
    Integer newLineNumber;
    int diffPosition;
}
