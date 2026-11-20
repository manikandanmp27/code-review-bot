package com.reviewbot.diff;

import com.reviewbot.diff.model.FileDiff;
import lombok.Builder;
import lombok.Value;

import java.util.List;

@Value
@Builder
public class DiffChunk {
    int chunkIndex;
    int totalChunks;
    List<FileDiff> files;
    int estimatedCharacters;
}
