package com.reviewbot.diff.model;

import lombok.Builder;
import lombok.Value;

import java.util.List;
import java.util.Optional;

@Value
@Builder
public class ParsedDiff {
    List<FileDiff> files;

    public Optional<FileDiff> getFile(String path) {
        if (path == null) {
            return Optional.empty();
        }
        return files.stream()
            .filter(f -> path.equals(f.getEffectivePath()) || path.equals(f.getNewPath()) || path.equals(f.getOldPath()))
            .findFirst();
    }

    public Optional<Integer> getDiffPosition(String path, int newLineNumber) {
        return getFile(path).flatMap(f -> f.getDiffPositionForNewLine(newLineNumber));
    }

    public boolean isLineInDiff(String path, int newLineNumber) {
        return getDiffPosition(path, newLineNumber).isPresent();
    }

    public boolean isLineAddedOrModified(String path, int newLineNumber) {
        return getFile(path).map(f -> f.isLineModified(newLineNumber)).orElse(false);
    }
}
