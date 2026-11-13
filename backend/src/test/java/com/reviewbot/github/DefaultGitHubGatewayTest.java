package com.reviewbot.github;

import com.reviewbot.github.model.PullRequestDetails;
import com.reviewbot.github.model.ReviewCommentSubmission;
import com.reviewbot.github.model.ReviewResult;
import com.reviewbot.github.model.ReviewSubmission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class DefaultGitHubGatewayTest {

    @Mock
    private GitHubInstallationTokenService tokenService;

    private MockRestServiceServer mockServer;
    private DefaultGitHubGateway gateway;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com");
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        gateway = new DefaultGitHubGateway(tokenService, restClient);
        when(tokenService.getInstallationToken(100L)).thenReturn("ghs_mock_token");
    }

    @Test
    void shouldFetchDiff() {
        String expectedDiff = "diff --git a/App.java b/App.java\n+class App {}";

        mockServer.expect(requestTo("https://api.github.com/repos/owner/repo/pulls/12"))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header("Authorization", "Bearer ghs_mock_token"))
            .andExpect(header("Accept", "application/vnd.github.v3.diff"))
            .andRespond(withSuccess(expectedDiff, MediaType.TEXT_PLAIN));

        String diff = gateway.fetchDiff(100L, "owner/repo", 12);
        assertEquals(expectedDiff, diff);
        mockServer.verify();
    }

    @Test
    void shouldFetchPullRequestDetails() {
        String prJson = """
            {
              "number": 12,
              "title": "Add feature",
              "body": "Description",
              "state": "open",
              "draft": false,
              "head": { "sha": "head123" },
              "base": { "sha": "base456" }
            }
            """;

        mockServer.expect(requestTo("https://api.github.com/repos/owner/repo/pulls/12"))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header("Authorization", "Bearer ghs_mock_token"))
            .andRespond(withSuccess(prJson, MediaType.APPLICATION_JSON));

        PullRequestDetails details = gateway.fetchPullRequestDetails(100L, "owner/repo", 12);
        assertNotNull(details);
        assertEquals(12, details.getPrNumber());
        assertEquals("head123", details.getHeadSha());
        assertEquals("base456", details.getBaseSha());
        assertFalse(details.isDraft());
        mockServer.verify();
    }

    @Test
    void shouldFetchRepositoryConfigIfExists() {
        String yamlConfig = "strictness: strict\nmax_comments: 5";

        mockServer.expect(requestTo("https://api.github.com/repos/owner/repo/contents/.reviewbot.yml?ref=head123"))
            .andExpect(method(HttpMethod.GET))
            .andRespond(withSuccess(yamlConfig, MediaType.TEXT_PLAIN));

        Optional<String> config = gateway.fetchRepositoryConfig(100L, "owner/repo", "head123");
        assertTrue(config.isPresent());
        assertEquals(yamlConfig, config.get());
        mockServer.verify();
    }

    @Test
    void shouldReturnEmptyWhenConfigNotFound() {
        mockServer.expect(requestTo("https://api.github.com/repos/owner/repo/contents/.reviewbot.yml?ref=head123"))
            .andExpect(method(HttpMethod.GET))
            .andRespond(withResourceNotFound());

        mockServer.expect(requestTo("https://api.github.com/repos/owner/repo/contents/.github/.reviewbot.yml?ref=head123"))
            .andExpect(method(HttpMethod.GET))
            .andRespond(withResourceNotFound());

        Optional<String> config = gateway.fetchRepositoryConfig(100L, "owner/repo", "head123");
        assertTrue(config.isEmpty());
        mockServer.verify();
    }

    @Test
    void shouldPostReview() {
        String responseJson = """
            {
              "id": 999,
              "html_url": "https://github.com/owner/repo/pull/12#pullrequestreview-999",
              "state": "COMMENTED",
              "submitted_at": "2026-11-13T12:00:00Z"
            }
            """;

        mockServer.expect(requestTo("https://api.github.com/repos/owner/repo/pulls/12/reviews"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "Bearer ghs_mock_token"))
            .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        ReviewSubmission submission = ReviewSubmission.builder()
            .commitSha("head123")
            .body("Overall PR Summary")
            .event("COMMENT")
            .comments(List.of(
                ReviewCommentSubmission.builder()
                    .path("src/App.java")
                    .position(5)
                    .body("Consider refactoring")
                    .build()
            ))
            .build();

        ReviewResult result = gateway.postReview(100L, "owner/repo", 12, submission);
        assertNotNull(result);
        assertEquals(999L, result.getId());
        assertEquals("COMMENTED", result.getState());
        mockServer.verify();
    }
}

