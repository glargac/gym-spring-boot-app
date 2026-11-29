package com.wellness.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(LlmProperties.class)
public class LlmConfig {

    private static final Logger log = LoggerFactory.getLogger(LlmConfig.class);

    /**
     * The one place that decides WHICH model implementation the app uses. With GEMINI_API_KEY set it is Gemini;
     * without it the app still starts and the explanation feature falls back to a template written by code.
     */
    @Bean
    public LlmClient llmClient(LlmProperties properties) {
        LlmProperties.Gemini gemini = properties.gemini();
        // One startup line that says whether AI is on and with which model, so a missing key is obvious. Never the key.
        log.info("AI explanations: {}", gemini.configured() ? "enabled (model " + gemini.model() + ")" : "disabled (no API key configured)");
        return gemini.configured() ? new GeminiClient(gemini) : new UnavailableLlmClient();
    }
}
