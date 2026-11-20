package com.reviewbot.diff;

import com.reviewbot.diff.model.ChangeType;
import com.reviewbot.diff.model.FileDiff;
import com.reviewbot.diff.model.ParsedDiff;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiffParserTest {

    private DiffParser parser;

    @BeforeEach
    void setUp() {
        parser = new DiffParser();
    }

    @Test
    void shouldParseSingleFileWithAdditionAndContext() {
        String diff = """
            diff --git a/src/App.java b/src/App.java
            index 1234567..89abcdef 100644
            --- a/src/App.java
            +++ b/src/App.java
            @@ -1,4 +1,5 @@
             package com.example;
            +import java.util.List;
             
             public class App {
            """;

        ParsedDiff parsed = parser.parse(diff);
        assertEquals(1, parsed.getFiles().size());

        FileDiff file = parsed.getFiles().get(0);
        assertEquals("src/App.java", file.getEffectivePath());
        assertEquals(ChangeType.MODIFIED, file.getChangeType());
        assertEquals(1, file.getHunks().size());

        // Line 1: context line "package com.example;" -> diff position 1
        assertEquals(Optional.of(1), file.getDiffPositionForNewLine(1));
        assertFalse(file.isLineModified(1));

        // Line 2: added line "import java.util.List;" -> diff position 2
        assertEquals(Optional.of(2), file.getDiffPositionForNewLine(2));
        assertTrue(file.isLineModified(2));

        // Line 3: context empty line -> diff position 3
        assertEquals(Optional.of(3), file.getDiffPositionForNewLine(3));
        assertFalse(file.isLineModified(3));

        // Line 4: context "public class App {" -> diff position 4
        assertEquals(Optional.of(4), file.getDiffPositionForNewLine(4));
    }

    @Test
    void shouldParseNewFileCreation() {
        String diff = """
            diff --git a/README.md b/README.md
            new file mode 100644
            index 0000000..abcdef1
            --- /dev/null
            +++ b/README.md
            @@ -0,0 +1,2 @@
            +# Title
            +Description
            """;

        ParsedDiff parsed = parser.parse(diff);
        assertEquals(1, parsed.getFiles().size());

        FileDiff file = parsed.getFiles().get(0);
        assertEquals("README.md", file.getEffectivePath());
        assertEquals(ChangeType.ADDED, file.getChangeType());
        assertEquals(2, file.getAddedLinesCount());

        assertEquals(Optional.of(1), file.getDiffPositionForNewLine(1));
        assertEquals(Optional.of(2), file.getDiffPositionForNewLine(2));
    }

    @Test
    void shouldParseMultipleHunksAndMaintainPositionOffsets() {
        String diff = """
            diff --git a/src/MathUtils.java b/src/MathUtils.java
            --- a/src/MathUtils.java
            +++ b/src/MathUtils.java
            @@ -10,3 +10,4 @@
              context10
             +added11
              context12
            @@ -50,3 +51,4 @@
              context51
             +added52
              context53
            """;

        ParsedDiff parsed = parser.parse(diff);
        FileDiff file = parsed.getFiles().get(0);
        assertEquals(2, file.getHunks().size());

        // First hunk:
        // pos 1: context10 (newLine 10)
        // pos 2: added11 (newLine 11)
        // pos 3: context12 (newLine 12)
        assertEquals(Optional.of(1), file.getDiffPositionForNewLine(10));
        assertEquals(Optional.of(2), file.getDiffPositionForNewLine(11));
        assertEquals(Optional.of(3), file.getDiffPositionForNewLine(12));

        // Second hunk continues diff position:
        // pos 4: context51 (newLine 51)
        // pos 5: added52 (newLine 52)
        // pos 6: context53 (newLine 53)
        assertEquals(Optional.of(4), file.getDiffPositionForNewLine(51));
        assertEquals(Optional.of(5), file.getDiffPositionForNewLine(52));
        assertEquals(Optional.of(6), file.getDiffPositionForNewLine(53));
    }

    @Test
    void shouldReturnEmptyWhenQueryingLineOutsideDiff() {
        String diff = """
            diff --git a/src/App.java b/src/App.java
            --- a/src/App.java
            +++ b/src/App.java
            @@ -1,2 +1,2 @@
            -oldLine
            +newLine
            """;

        ParsedDiff parsed = parser.parse(diff);
        assertFalse(parsed.isLineInDiff("src/App.java", 999));
        assertEquals(Optional.empty(), parsed.getDiffPosition("src/App.java", 999));
    }
}
