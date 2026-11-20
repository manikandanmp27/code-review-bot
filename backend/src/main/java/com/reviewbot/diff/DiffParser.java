package com.reviewbot.diff;

import com.reviewbot.diff.model.ChangeType;
import com.reviewbot.diff.model.DiffHunk;
import com.reviewbot.diff.model.DiffLine;
import com.reviewbot.diff.model.DiffLineType;
import com.reviewbot.diff.model.FileDiff;
import com.reviewbot.diff.model.ParsedDiff;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class DiffParser {

    private static final Pattern HUNK_HEADER_PATTERN =
        Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@(.*)$");

    public ParsedDiff parse(String rawDiff) {
        if (rawDiff == null || rawDiff.isBlank()) {
            return ParsedDiff.builder().files(Collections.emptyList()).build();
        }

        List<FileDiff> files = new ArrayList<>();
        String[] lines = rawDiff.split("\\r?\\n");

        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            if (line.startsWith("diff --git ")) {
                FileParseResult result = parseFileDiff(lines, i);
                files.add(result.fileDiff);
                i = result.nextIndex;
            } else {
                i++;
            }
        }

        return ParsedDiff.builder().files(files).build();
    }

    private FileParseResult parseFileDiff(String[] lines, int startIndex) {
        String headerLine = lines[startIndex];
        String[] parts = headerLine.substring("diff --git ".length()).split(" ");
        String oldPath = parts.length > 0 ? stripPrefix(parts[0]) : null;
        String newPath = parts.length > 1 ? stripPrefix(parts[1]) : oldPath;

        ChangeType changeType = ChangeType.MODIFIED;
        boolean isBinary = false;
        List<DiffHunk> hunks = new ArrayList<>();

        int i = startIndex + 1;
        int currentDiffPosition = 0;

        while (i < lines.length && !lines[i].startsWith("diff --git ")) {
            String currentLine = lines[i];

            if (currentLine.startsWith("new file mode ")) {
                changeType = ChangeType.ADDED;
                i++;
            } else if (currentLine.startsWith("deleted file mode ")) {
                changeType = ChangeType.DELETED;
                i++;
            } else if (currentLine.startsWith("rename from ")) {
                oldPath = currentLine.substring("rename from ".length()).trim();
                changeType = ChangeType.RENAMED;
                i++;
            } else if (currentLine.startsWith("rename to ")) {
                newPath = currentLine.substring("rename to ".length()).trim();
                changeType = ChangeType.RENAMED;
                i++;
            } else if (currentLine.startsWith("Binary files ") || currentLine.contains("GIT binary patch")) {
                isBinary = true;
                i++;
            } else if (currentLine.startsWith("--- ")) {
                if (currentLine.startsWith("--- /dev/null")) {
                    changeType = ChangeType.ADDED;
                } else if (oldPath == null) {
                    oldPath = stripPrefix(currentLine.substring(4).trim());
                }
                i++;
            } else if (currentLine.startsWith("+++ ")) {
                if (currentLine.startsWith("+++ /dev/null")) {
                    changeType = ChangeType.DELETED;
                } else {
                    newPath = stripPrefix(currentLine.substring(4).trim());
                }
                i++;
            } else if (currentLine.startsWith("@@ ")) {
                HunkParseResult hunkResult = parseHunk(lines, i, currentDiffPosition);
                hunks.add(hunkResult.hunk);
                currentDiffPosition = hunkResult.lastDiffPosition;
                i = hunkResult.nextIndex;
            } else {
                i++;
            }
        }

        FileDiff fileDiff = FileDiff.builder()
            .oldPath(oldPath)
            .newPath(newPath)
            .changeType(changeType)
            .binary(isBinary)
            .hunks(hunks)
            .build();

        return new FileParseResult(fileDiff, i);
    }

    private HunkParseResult parseHunk(String[] lines, int startIndex, int startingPosition) {
        String header = lines[startIndex];
        Matcher matcher = HUNK_HEADER_PATTERN.matcher(header);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Malformed hunk header: " + header);
        }

        int oldStart = Integer.parseInt(matcher.group(1));
        int oldLength = matcher.group(2) != null ? Integer.parseInt(matcher.group(2)) : 1;
        int newStart = Integer.parseInt(matcher.group(3));
        int newLength = matcher.group(4) != null ? Integer.parseInt(matcher.group(4)) : 1;

        List<DiffLine> diffLines = new ArrayList<>();
        int currentOldLine = oldStart;
        int currentNewLine = newStart;
        int diffPosition = startingPosition;

        int i = startIndex + 1;
        while (i < lines.length) {
            String line = lines[i];
            if (line.startsWith("@@ ") || line.startsWith("diff --git ")) {
                break;
            }

            diffPosition++;

            if (line.startsWith("+")) {
                diffLines.add(DiffLine.builder()
                    .type(DiffLineType.ADDED)
                    .content(line.substring(1))
                    .newLineNumber(currentNewLine)
                    .diffPosition(diffPosition)
                    .build());
                currentNewLine++;
            } else if (line.startsWith("-")) {
                diffLines.add(DiffLine.builder()
                    .type(DiffLineType.DELETED)
                    .content(line.substring(1))
                    .oldLineNumber(currentOldLine)
                    .diffPosition(diffPosition)
                    .build());
                currentOldLine++;
            } else if (line.startsWith(" ") || line.isEmpty()) {
                String content = line.startsWith(" ") ? line.substring(1) : "";
                diffLines.add(DiffLine.builder()
                    .type(DiffLineType.CONTEXT)
                    .content(content)
                    .oldLineNumber(currentOldLine)
                    .newLineNumber(currentNewLine)
                    .diffPosition(diffPosition)
                    .build());
                currentOldLine++;
                currentNewLine++;
            } else if (line.startsWith("\\ No newline at end of file")) {
                // Git indicator line, does not increment line numbers
            } else {
                break;
            }
            i++;
        }

        DiffHunk hunk = DiffHunk.builder()
            .oldStart(oldStart)
            .oldLength(oldLength)
            .newStart(newStart)
            .newLength(newLength)
            .header(header)
            .lines(diffLines)
            .build();

        return new HunkParseResult(hunk, i, diffPosition);
    }

    private String stripPrefix(String path) {
        if (path == null) {
            return null;
        }
        if (path.startsWith("a/") || path.startsWith("b/")) {
            return path.substring(2);
        }
        return path;
    }

    private record FileParseResult(FileDiff fileDiff, int nextIndex) {}
    private record HunkParseResult(DiffHunk hunk, int nextIndex, int lastDiffPosition) {}
}
