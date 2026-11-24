package com.reviewbot.analysis;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reviewbot.analysis.model.AnalysisRequest;
import com.reviewbot.analysis.model.AnalysisResult;
import com.reviewbot.analysis.model.RawFinding;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
public class GeminiAnalysisProvider implements AnalysisProvider {

    private static final String GEMINI_API_URL = "https://generativelanguage.googleapis.com/v1beta";

    private final AnalysisProperties properties;
    private final PromptBuilder promptBuilder;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    @Autowired
    public GeminiAnalysisProvider(AnalysisProperties properties, PromptBuilder promptBuilder, ObjectMapper objectMapper) {
        this(
            properties,
            promptBuilder,
            objectMapper,
            RestClient.builder().baseUrl(GEMINI_API_URL).build()
        );
    }

    public GeminiAnalysisProvider(
        AnalysisProperties properties,
        PromptBuilder promptBuilder,
        ObjectMapper objectMapper,
        RestClient restClient
    ) {
        this.properties = properties;
        this.promptBuilder = promptBuilder;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
    }

    @Override
    public AnalysisResult analyzeChunk(AnalysisRequest request) {
        String apiKey = properties.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            log.warn("Gemini API key is not configured (app.analysis.api-key). Skipping LLM analysis.");
            return AnalysisResult.builder()
                .summary("Analysis skipped: API key not configured")
                .findings(Collections.emptyList())
                .build();
        }

        String systemPrompt = promptBuilder.buildSystemPrompt(request.getStrictness());
        String userPrompt = promptBuilder.buildUserPrompt(request);

        Map<String, Object> requestBody = Map.of(
            "system_instruction", Map.of(
                "parts", List.of(Map.of("text", systemPrompt))
            ),
            "contents", List.of(
                Map.of(
                    "role", "user",
                    "parts", List.of(Map.of("text", userPrompt))
                )
            ),
            "generationConfig", Map.of(
                "response_mime_type", "application/json",
                "temperature", 0.2
            )
        );

        String model = properties.getModel() != null ? properties.getModel() : "gemini-1.5-pro";

        try {
            GeminiResponse response = restClient.post()
                .uri("/models/{model}:generateContent?key={apiKey}", model, apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(requestBody)
                .retrieve()
                .body(GeminiResponse.class);

            if (response == null || response.getCandidates() == null || response.getCandidates().isEmpty()) {
                return AnalysisResult.builder()
                    .summary("No response from analysis model")
                    .findings(Collections.emptyList())
                    .build();
            }

            String jsonText = response.getCandidates().get(0).getContent().getParts().get(0).getText();
            ParsedGeminiOutput parsed = objectMapper.readValue(jsonText, ParsedGeminiOutput.class);

            return AnalysisResult.builder()
                .summary(parsed.getSummary())
                .findings(parsed.getFindings() != null ? parsed.getFindings() : Collections.emptyList())
                .rawResponse(jsonText)
                .build();

        } catch (Exception e) {
            log.error("Failed to analyze diff chunk: {}", e.getMessage(), e);
            return AnalysisResult.builder()
                .summary("Analysis failed due to error: " + e.getMessage())
                .findings(Collections.emptyList())
                .build();
        }
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class GeminiResponse {
        private List<Candidate> candidates;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class Candidate {
        private Content content;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class Content {
        private List<Part> parts;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class Part {
        private String text;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class ParsedGeminiOutput {
        private String summary;
        private List<RawFinding> findings;
    }
}
