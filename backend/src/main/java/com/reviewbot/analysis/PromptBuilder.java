package com.reviewbot.analysis;

import com.reviewbot.analysis.model.AnalysisRequest;
import com.reviewbot.diff.DiffChunk;
import com.reviewbot.diff.model.DiffHunk;
import com.reviewbot.diff.model.DiffLine;
import com.reviewbot.diff.model.DiffLineType;
import com.reviewbot.diff.model.FileDiff;
import org.springframework.stereotype.Component;

@Component
public class PromptBuilder {

    public String buildSystemPrompt(String strictness) {
        return """
            You are a Senior Principal Software Engineer performing an automated, rigorous code review on a pull request.
            Your job is to identify real defects:
            - Critical and High bugs: null pointer exceptions, resource leaks, concurrency issues, edge-case flaws, logic inversions.
            - Security vulnerabilities: SQL injection, path traversal, hardcoded secrets, unsafe deserialization, missing authentication/authorization.
            - Performance degradation: N+1 database queries, inefficient algorithms, unindexed lookups in hot paths.
            
            Strict Guidelines:
            1. ONLY comment on code that was ADDED or MODIFIED in the diff. Never comment on unchanged context lines or external files.
            2. Be actionable and concise. Explain the problem, why it is dangerous, and suggest a fix.
            3. Do not complain about trivial stylistic preferences, missing docstrings, or formatting unless it impacts correctness.
            4. If a concrete code fix is possible, supply the exact replacement in the 'suggestion' field.
            5. Assign confidence between 0.0 (uncertain) and 1.0 (certain). Be strict: drop any findings below 0.6.
            6. Output MUST strictly conform to the requested JSON schema.
            Strictness level: """ + (strictness != null ? strictness : "balanced");
    }

    public String buildUserPrompt(AnalysisRequest request) {
        StringBuilder sb = new StringBuilder();
        sb.append("Review the following pull request diff chunk (")
          .append(request.getChunk().getChunkIndex())
          .append(" of ")
          .append(request.getChunk().getTotalChunks())
          .append(") for repository: ")
          .append(request.getRepoFullName())
          .append(", PR #")
          .append(request.getPrNumber())
          .append("\n\n");

        if (request.getRepoConfigYaml() != null && !request.getRepoConfigYaml().isBlank()) {
            sb.append("Repository .reviewbot.yml configuration:\n```yaml\n")
              .append(request.getRepoConfigYaml())
              .append("\n```\n\n");
        }

        sb.append("Diff changes to review:\n");
        for (FileDiff file : request.getChunk().getFiles()) {
            sb.append("--- File: ").append(file.getEffectivePath())
              .append(" (").append(file.getChangeType()).append(")\n");

            for (DiffHunk hunk : file.getHunks()) {
                sb.append(hunk.getHeader()).append("\n");
                for (DiffLine line : hunk.getLines()) {
                    char prefix = switch (line.getType()) {
                        case ADDED -> '+';
                        case DELETED -> '-';
                        case CONTEXT -> ' ';
                    };
                    sb.append(prefix).append(line.getContent()).append("\n");
                }
            }
            sb.append("\n");
        }

        sb.append("""
            Return your findings as a JSON object adhering to this schema:
            {
              "summary": "Brief 1-2 sentence overview of changes in this chunk and overall risk",
              "findings": [
                {
                  "file_path": "exact/file/path.ext",
                  "line_number": 42,
                  "severity": "CRITICAL|HIGH|MEDIUM|LOW|INFO",
                  "category": "BUG|SECURITY|PERFORMANCE|READABILITY|SUGGESTION",
                  "confidence": 0.95,
                  "message": "Clear explanation of the issue and why it matters",
                  "evidence": "exact code snippet from diff",
                  "suggestion": "optional replacement code snippet"
                }
              ]
            }
            If there are no legitimate issues in this chunk, return: {"summary": "No issues found", "findings": []}
            """);

        return sb.toString();
    }
}
