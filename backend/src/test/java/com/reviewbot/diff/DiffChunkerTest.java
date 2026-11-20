package com.reviewbot.diff;

import com.reviewbot.diff.model.ChangeType;
import com.reviewbot.diff.model.DiffHunk;
import com.reviewbot.diff.model.DiffLine;
import com.reviewbot.diff.model.DiffLineType;
import com.reviewbot.diff.model.FileDiff;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiffChunkerTest {

    private DiffChunker chunker;

    @BeforeEach
    void setUp() {
        chunker = new DiffChunker();
    }

    @Test
    void shouldPrioritizeSourceCodeAheadOfTestsAndDocs() {
        FileDiff testFile = createFile("src/test/java/AppTest.java", "test code");
        FileDiff docFile = createFile("docs/README.md", "documentation");
        FileDiff srcFile = createFile("src/main/java/App.java", "source code");

        List<DiffChunk> chunks = chunker.chunk(List.of(testFile, docFile, srcFile));
        assertEquals(1, chunks.size());

        List<FileDiff> ordered = chunks.get(0).getFiles();
        assertEquals("src/main/java/App.java", ordered.get(0).getEffectivePath());
        assertEquals("src/test/java/AppTest.java", ordered.get(1).getEffectivePath());
        assertEquals("docs/README.md", ordered.get(2).getEffectivePath());
    }

    @Test
    void shouldSplitIntoMultipleChunksWhenLimitExceeded() {
        FileDiff file1 = createFile("File1.java", "A".repeat(150));
        FileDiff file2 = createFile("File2.java", "B".repeat(150));

        // Limit chunk to 200 chars so file1 and file2 must be split into separate chunks
        List<DiffChunk> chunks = chunker.chunk(List.of(file1, file2), 200);

        assertEquals(2, chunks.size());
        assertEquals(1, chunks.get(0).getChunkIndex());
        assertEquals(2, chunks.get(0).getTotalChunks());
        assertEquals(2, chunks.get(1).getChunkIndex());
        assertEquals(2, chunks.get(1).getTotalChunks());
    }

    private FileDiff createFile(String path, String content) {
        DiffLine line = DiffLine.builder()
            .type(DiffLineType.ADDED)
            .content(content)
            .newLineNumber(1)
            .diffPosition(1)
            .build();

        DiffHunk hunk = DiffHunk.builder()
            .oldStart(1)
            .oldLength(0)
            .newStart(1)
            .newLength(1)
            .header("@@ -1,0 +1,1 @@")
            .lines(List.of(line))
            .build();

        return FileDiff.builder()
            .newPath(path)
            .changeType(ChangeType.ADDED)
            .hunks(List.of(hunk))
            .build();
    }
}
