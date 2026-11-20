package com.reviewbot.diff;

import com.reviewbot.diff.model.FileDiff;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

@Component
public class DiffFileFilter {

    private static final Set<String> DEFAULT_IGNORED_PATTERNS = Set.of(
        "**/*.lock",
        "**/package-lock.json",
        "**/yarn.lock",
        "**/pnpm-lock.yaml",
        "**/Cargo.lock",
        "**/Gemfile.lock",
        "**/composer.lock",
        "**/go.sum",
        "**/*.min.js",
        "**/*.min.css",
        "**/*.map",
        "**/node_modules/**",
        "**/vendor/**",
        "**/dist/**",
        "**/build/**",
        "**/target/**",
        "**/.git/**",
        "**/*.png",
        "**/*.jpg",
        "**/*.jpeg",
        "**/*.gif",
        "**/*.ico",
        "**/*.svg",
        "**/*.pdf",
        "**/*.zip",
        "**/*.tar.gz",
        "**/*.class",
        "**/*.jar"
    );

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public boolean isIgnored(String path, List<String> customIgnorePatterns) {
        if (path == null || path.isBlank()) {
            return true;
        }

        String normalizedPath = path.replace('\\', '/');
        if (normalizedPath.startsWith("/")) {
            normalizedPath = normalizedPath.substring(1);
        }

        for (String pattern : DEFAULT_IGNORED_PATTERNS) {
            if (pathMatcher.match(pattern, normalizedPath)) {
                return true;
            }
        }

        if (customIgnorePatterns != null) {
            for (String pattern : customIgnorePatterns) {
                if (pattern != null && !pattern.isBlank()) {
                    String normPattern = pattern.replace('\\', '/').trim();
                    if (pathMatcher.match(normPattern, normalizedPath)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    public List<FileDiff> filter(List<FileDiff> fileDiffs, List<String> customIgnorePatterns) {
        if (fileDiffs == null) {
            return Collections.emptyList();
        }

        List<FileDiff> allowed = new ArrayList<>();
        for (FileDiff file : fileDiffs) {
            if (file.isBinary()) {
                continue;
            }
            if (!isIgnored(file.getEffectivePath(), customIgnorePatterns)) {
                allowed.add(file);
            }
        }
        return allowed;
    }
}
