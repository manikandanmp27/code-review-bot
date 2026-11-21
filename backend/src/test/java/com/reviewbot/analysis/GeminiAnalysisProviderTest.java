package com.reviewbot.analysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reviewbot.analysis.model.AnalysisRequest;
import com.reviewbot.analysis.model.AnalysisResult;
import com.reviewbot.diff.DiffChunk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiAnalysisProviderTest {

    private AnalysisProperties properties;
    private PromptBuilder promptBuilder;
    private ObjectMapper objectMapper;
    private MockRestServiceServer mockServer;
    private GeminiAnalysisProvider provider;

    @BeforeEach
    void setUp() {
        properties = new AnalysisProperties();
        properties.setApiKey("test-gemini-key");
        properties.setModel("gemini-1.5-pro");

        promptBuilder = new PromptBuilder();
        objectMapper = new ObjectMapper();

        RestClient.Builder builder = RestClient.builder().baseUrl("https://generativelanguage.googleapis.com/v1beta");
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        provider = new GeminiAnalysisProvider(properties, promptBuilder, objectMapper, restClient);
    }

    @Test
    void shouldSkipGracefullyWhenApiKeyIsMissing() {
        properties.setApiKey("");
        GeminiAnalysisProvider emptyKeyProvider = new GeminiAnalysisProvider(properties, promptBuilder, objectMapper);

        DiffChunk chunk = DiffChunk.builder().chunkIndex(1).totalChunks(1).files(Collections.emptyList()).build();
        AnalysisRequest request = AnalysisRequest.builder().chunk(chunk).build();

        AnalysisResult result = emptyKeyProvider.analyzeChunk(request);
        assertNotNull(result);
        assertTrue(result.getSummary().contains("API key not configured"));
        assertTrue(result.getFindings().isEmpty());
    }

    @Test
    void shouldAnalyzeChunkSuccessfullyWithMockResponse() {
        DiffChunk chunk = DiffChunk.builder().chunkIndex(1).totalChunks(1).files(Collections.emptyList()).build();
        AnalysisRequest request = AnalysisRequest.builder()
            .chunk(chunk)
            .repoFullName("owner/repo")
            .prNumber(10)
            .build();

        String geminiJson = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "text": "{\\"summary\\":\\"Found 1 bug\\",\\"findings\\":[{\\"file_path\\":\\"App.java\\",\\"line_number\\":25,\\"severity\\":\\"HIGH\\",\\"category\\":\\"BUG\\",\\"confidence\\":0.95,\\"message\\":\\"Null pointer risk\\"}]}"
                      }
                    ]
                  }
                }
              ]
            }
            """;

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-pro:generateContent?key=test-gemini-key"))
            .andExpect(method(HttpMethod.POST))
            .andRespond(withSuccess(geminiJson, MediaType.APPLICATION_JSON));

        AnalysisResult result = provider.analyzeChunk(request);
        assertNotNull(result);
        assertEquals("Found 1 bug", result.getSummary());
        assertEquals(1, result.getFindings().size());
        assertEquals("App.java", result.getFindings().get(0).getFilePath());
        assertEquals(25, result.getFindings().get(0).getLineNumber());

        mockServer.verify();
    }
}
