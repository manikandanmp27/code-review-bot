package com.reviewbot.diff.model;

import lombok.Builder;
import lombok.Value;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Value
@Builder
public class FileDiff {
    String oldPath;
    String newPath;
    ChangeType changeType;
    boolean binary;
    @Builder.Default
    List<DiffHunk> hunks = Collections.emptyList();

    public String getEffectivePath() {
        return newPath != null ? newPath : oldPath;
    }

    public Optional<Integer> getDiffPositionForNewLine(int newLineNumber) {
        if (binary) {
            return Optional.empty();
        }
        for (DiffHunk hunk : hunks) {
            for (DiffLine line : hunk.getLines()) {
                if (line.getNewLineNumber() != null && line.getNewLineNumber() == newLineNumber) {
                    return Optional.of(line.getDiffPosition());
                }
            }
        }
        return Optional.empty();
    }

    public boolean isLineModified(int newLineNumber) {
        if (binary) {
            return false;
        }
        for (DiffHunk hunk : hunks) {
            for (DiffLine line : hunk.getLines()) {
                if (line.getNewLineNumber() != null && line.getNewLineNumber() == newLineNumber) {
                    return line.getType() == DiffLineType.ADDED;
                }
            }
        }
        return false;
    }

    public int getAddedLinesCount() {
        int count = 0;
        for (DiffHunk hunk : hunks) {
            for (DiffLine line : hunk.getLines()) {
                if (line.getType() == DiffLineType.ADDED) {
                    count++;
                }
            }
        }
        return count;
    }

    public int getDeletedLinesCount() {
        int count = 0;
        for (DiffHunk hunk : hunks) {
            for (DiffLine line : hunk.getLines()) {
                if (line.getType() == DiffLineType.DELETED) {
                    count++;
                }
            }
        }
        return count;
    }
}
