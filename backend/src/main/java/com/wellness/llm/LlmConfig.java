package com.wellness.llm;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(LlmProperties.class)
public class LlmConfig {

    /**
     * The one place that decides WHICH model implementation the app uses. With GEMINI_API_KEY set it is Gemini;
     * without it the app still starts and the explanation feature falls back to a template written by code.
     */
    @Bean
    public LlmClient llmClient(LlmProperties properties) {
        LlmProperties.Gemini gemini = properties.gemini();
        return gemini.configured() ? new GeminiClient(gemini) : new UnavailableLlmClient();
    }
}
