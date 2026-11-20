package com.reviewbot.diff;

import com.reviewbot.diff.model.DiffHunk;
import com.reviewbot.diff.model.DiffLine;
import com.reviewbot.diff.model.FileDiff;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Component
public class DiffChunker {

    public static final int DEFAULT_MAX_CHUNK_CHARACTERS = 32_000;

    public List<DiffChunk> chunk(List<FileDiff> fileDiffs) {
        return chunk(fileDiffs, DEFAULT_MAX_CHUNK_CHARACTERS);
    }

    public List<DiffChunk> chunk(List<FileDiff> fileDiffs, int maxChunkCharacters) {
        if (fileDiffs == null || fileDiffs.isEmpty()) {
            return List.of();
        }

        List<FileDiff> prioritized = new ArrayList<>(fileDiffs);
        prioritized.sort(Comparator.comparingInt(this::priorityWeight));

        List<List<FileDiff>> rawChunks = new ArrayList<>();
        List<FileDiff> currentChunk = new ArrayList<>();
        int currentChunkSize = 0;

        for (FileDiff file : prioritized) {
            int fileSize = estimateFileSize(file);

            if (fileSize > maxChunkCharacters) {
                if (!currentChunk.isEmpty()) {
                    rawChunks.add(currentChunk);
                    currentChunk = new ArrayList<>();
                    currentChunkSize = 0;
                }
                List<FileDiff> splitFiles = splitLargeFile(file, maxChunkCharacters);
                for (FileDiff subFile : splitFiles) {
                    rawChunks.add(List.of(subFile));
                }
                continue;
            }

            if (currentChunkSize + fileSize > maxChunkCharacters && !currentChunk.isEmpty()) {
                rawChunks.add(currentChunk);
                currentChunk = new ArrayList<>();
                currentChunkSize = 0;
            }

            currentChunk.add(file);
            currentChunkSize += fileSize;
        }

        if (!currentChunk.isEmpty()) {
            rawChunks.add(currentChunk);
        }

        int total = rawChunks.size();
        List<DiffChunk> chunks = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            List<FileDiff> chunkFiles = rawChunks.get(i);
            int estChars = chunkFiles.stream().mapToInt(this::estimateFileSize).sum();
            chunks.add(DiffChunk.builder()
                .chunkIndex(i + 1)
                .totalChunks(total)
                .files(chunkFiles)
                .estimatedCharacters(estChars)
                .build());
        }

        return chunks;
    }

    private int estimateFileSize(FileDiff file) {
        int chars = file.getEffectivePath().length() + 50;
        for (DiffHunk hunk : file.getHunks()) {
            chars += hunk.getHeader().length() + 2;
            for (DiffLine line : hunk.getLines()) {
                chars += line.getContent().length() + 2;
            }
        }
        return chars;
    }

    private List<FileDiff> splitLargeFile(FileDiff file, int maxChunkCharacters) {
        List<FileDiff> slices = new ArrayList<>();
        List<DiffHunk> currentHunks = new ArrayList<>();
        int currentHunkSize = 0;

        for (DiffHunk hunk : file.getHunks()) {
            int hunkSize = hunk.getHeader().length() + 2;
            for (DiffLine line : hunk.getLines()) {
                hunkSize += line.getContent().length() + 2;
            }

            if (currentHunkSize + hunkSize > maxChunkCharacters && !currentHunks.isEmpty()) {
                slices.add(FileDiff.builder()
                    .oldPath(file.getOldPath())
                    .newPath(file.getNewPath())
                    .changeType(file.getChangeType())
                    .binary(file.isBinary())
                    .hunks(currentHunks)
                    .build());
                currentHunks = new ArrayList<>();
                currentHunkSize = 0;
            }

            currentHunks.add(hunk);
            currentHunkSize += hunkSize;
        }

        if (!currentHunks.isEmpty()) {
            slices.add(FileDiff.builder()
                .oldPath(file.getOldPath())
                .newPath(file.getNewPath())
                .changeType(file.getChangeType())
                .binary(file.isBinary())
                .hunks(currentHunks)
                .build());
        }

        return slices.isEmpty() ? List.of(file) : slices;
    }

    private int priorityWeight(FileDiff file) {
        String path = file.getEffectivePath().toLowerCase();
        if (path.contains("test") || path.contains("spec")) {
            return 2;
        }
        if (path.endsWith(".md") || path.endsWith(".txt") || path.endsWith(".rst") || path.contains("doc")) {
            return 3;
        }
        if (path.endsWith(".yml") || path.endsWith(".yaml") || path.endsWith(".json") || path.endsWith(".xml")) {
            return 1;
        }
        return 0; // Source code gets highest priority (lowest weight)
    }
}
