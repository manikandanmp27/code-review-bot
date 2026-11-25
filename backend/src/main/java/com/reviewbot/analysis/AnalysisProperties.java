package com.reviewbot.analysis;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.analysis")
@Getter
@Setter
public class AnalysisProperties {

    private String provider = "gemini";
    private String apiKey;
    private String model = "gemini-2.5-flash";
    private int timeoutMs = 30000;
}
