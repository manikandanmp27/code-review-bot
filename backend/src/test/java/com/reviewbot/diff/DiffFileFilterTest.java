package com.reviewbot.diff;

import com.reviewbot.diff.model.ChangeType;
import com.reviewbot.diff.model.FileDiff;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiffFileFilterTest {

    private DiffFileFilter filter;

    @BeforeEach
    void setUp() {
        filter = new DiffFileFilter();
    }

    @Test
    void shouldIgnoreStandardLockfiles() {
        assertTrue(filter.isIgnored("package-lock.json", null));
        assertTrue(filter.isIgnored("sub/dir/pnpm-lock.yaml", null));
        assertTrue(filter.isIgnored("yarn.lock", null));
        assertTrue(filter.isIgnored("Cargo.lock", null));
    }

    @Test
    void shouldIgnoreMinifiedAndBinaryAssets() {
        assertTrue(filter.isIgnored("bundle.min.js", null));
        assertTrue(filter.isIgnored("styles.min.css", null));
        assertTrue(filter.isIgnored("assets/logo.png", null));
        assertTrue(filter.isIgnored("build/libs/app.jar", null));
    }

    @Test
    void shouldAllowRegularSourceCode() {
        assertFalse(filter.isIgnored("src/main/java/App.java", null));
        assertFalse(filter.isIgnored("frontend/src/index.tsx", null));
        assertFalse(filter.isIgnored("pom.xml", null));
    }

    @Test
    void shouldSupportCustomIgnorePatterns() {
        List<String> customPatterns = List.of("**/generated/**", "*.proto");

        assertTrue(filter.isIgnored("src/generated/Schema.java", customPatterns));
        assertTrue(filter.isIgnored("service.proto", customPatterns));
        assertFalse(filter.isIgnored("src/controller/UserController.java", customPatterns));
    }

    @Test
    void shouldFilterFileDiffList() {
        FileDiff sourceFile = FileDiff.builder()
            .newPath("src/App.java")
            .changeType(ChangeType.MODIFIED)
            .build();

        FileDiff lockFile = FileDiff.builder()
            .newPath("package-lock.json")
            .changeType(ChangeType.MODIFIED)
            .build();

        FileDiff binaryFile = FileDiff.builder()
            .newPath("image.png")
            .binary(true)
            .build();

        List<FileDiff> filtered = filter.filter(List.of(sourceFile, lockFile, binaryFile), Collections.emptyList());
        assertEquals(1, filtered.size());
        assertEquals("src/App.java", filtered.get(0).getNewPath());
    }
}
