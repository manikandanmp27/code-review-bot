package com.reviewbot.diff.model;

import lombok.Builder;
import lombok.Value;

import java.util.List;

@Value
@Builder
public class DiffHunk {
    int oldStart;
    int oldLength;
    int newStart;
    int newLength;
    String header;
    List<DiffLine> lines;
}
