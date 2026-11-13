package com.reviewbot.github;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.github")
@Getter
@Setter
public class GitHubProperties {

    private String appId;
    private String webhookSecret;
    private String privateKeyPath;
    private String privateKey;
    private String apiUrl = "https://api.github.com";
}

