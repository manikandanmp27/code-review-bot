package com.reviewbot.github;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class GitHubInstallationTokenServiceTest {

    @Mock
    private GitHubJwtProvider jwtProvider;

    private MockRestServiceServer mockServer;
    private GitHubInstallationTokenService tokenService;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.github.com");
        mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        tokenService = new GitHubInstallationTokenService(jwtProvider, restClient);
    }

    @Test
    void shouldFetchAndCacheInstallationToken() {
        when(jwtProvider.generateAppToken()).thenReturn("mock.jwt.token");

        String responseJson = "{\"token\":\"ghs_test123\",\"expires_at\":\"2099-01-01T00:00:00Z\"}";

        mockServer.expect(requestTo("https://api.github.com/app/installations/789/access_tokens"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("Authorization", "Bearer mock.jwt.token"))
            .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        String token1 = tokenService.getInstallationToken(789L);
        assertEquals("ghs_test123", token1);

        String token2 = tokenService.getInstallationToken(789L);
        assertEquals("ghs_test123", token2);

        mockServer.verify();
        verify(jwtProvider, times(1)).generateAppToken();
    }
}

