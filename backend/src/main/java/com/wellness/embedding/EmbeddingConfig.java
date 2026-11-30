package com.wellness.embedding;

import com.wellness.llm.LlmProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmbeddingConfig {

    /** Same provider account as the explanations, so the same key, base URL and timeout (app.llm.gemini.*). */
    @Bean
    public EmbeddingClient embeddingClient(LlmProperties properties) {
        LlmProperties.Gemini gemini = properties.gemini();
        return gemini.configured() ? new GeminiEmbeddingClient(gemini) : new UnavailableEmbeddingClient();
    }
}
