package com.reviewbot.analysis;

import com.reviewbot.analysis.model.AnalysisRequest;
import com.reviewbot.diff.DiffChunk;
import com.reviewbot.diff.model.ChangeType;
import com.reviewbot.diff.model.DiffHunk;
import com.reviewbot.diff.model.DiffLine;
import com.reviewbot.diff.model.DiffLineType;
import com.reviewbot.diff.model.FileDiff;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptBuilderTest {

    private PromptBuilder promptBuilder;

    @BeforeEach
    void setUp() {
        promptBuilder = new PromptBuilder();
    }

    @Test
    void shouldBuildSystemPromptWithStrictness() {
        String prompt = promptBuilder.buildSystemPrompt("strict");
        assertNotNull(prompt);
        assertTrue(prompt.contains("Senior Principal Software Engineer"));
        assertTrue(prompt.contains("Strictness level: strict"));
    }

    @Test
    void shouldBuildUserPromptWithDiffAndSchema() {
        DiffLine line = DiffLine.builder()
            .type(DiffLineType.ADDED)
            .content("String secret = \"12345\";")
            .newLineNumber(10)
            .diffPosition(1)
            .build();

        DiffHunk hunk = DiffHunk.builder()
            .oldStart(10)
            .oldLength(0)
            .newStart(10)
            .newLength(1)
            .header("@@ -10,0 +10,1 @@")
            .lines(List.of(line))
            .build();

        FileDiff file = FileDiff.builder()
            .newPath("src/Config.java")
            .changeType(ChangeType.ADDED)
            .hunks(List.of(hunk))
            .build();

        DiffChunk chunk = DiffChunk.builder()
            .chunkIndex(1)
            .totalChunks(1)
            .files(List.of(file))
            .estimatedCharacters(100)
            .build();

        AnalysisRequest request = AnalysisRequest.builder()
            .chunk(chunk)
            .repoFullName("owner/repo")
            .prNumber(42)
            .repoConfigYaml("max_comments: 5")
            .strictness("strict")
            .build();

        String prompt = promptBuilder.buildUserPrompt(request);
        assertTrue(prompt.contains("PR #42"));
        assertTrue(prompt.contains("owner/repo"));
        assertTrue(prompt.contains("src/Config.java"));
        assertTrue(prompt.contains("+String secret = \"12345\";"));
        assertTrue(prompt.contains("max_comments: 5"));
        assertTrue(prompt.contains("\"findings\":"));
    }
}
