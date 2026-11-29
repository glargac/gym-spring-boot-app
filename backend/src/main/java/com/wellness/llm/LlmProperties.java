package com.wellness.llm;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bound from "app.llm.*". The API key comes from the GEMINI_API_KEY environment variable, never from a file in the repo. */
@ConfigurationProperties("app.llm")
public record LlmProperties(Gemini gemini) {

    public LlmProperties {
        if (gemini == null) {
            gemini = new Gemini(null, null, null, null);
        }
    }

    public record Gemini(String apiKey, String model, String baseUrl, Duration timeout) {

        public Gemini {
            model = isBlank(model) ? "gemini-2.5-flash" : model;
            baseUrl = isBlank(baseUrl) ? "https://generativelanguage.googleapis.com" : baseUrl;
            timeout = timeout == null ? Duration.ofSeconds(20) : timeout;
        }

        public boolean configured() {
            return !isBlank(apiKey);
        }

        /** A generated toString would print the key into any log that prints the properties. */
        @Override
        public String toString() {
            return "Gemini[model=" + model + ", apiKey=" + (configured() ? "***" : "(not set)") + "]";
        }

        private static boolean isBlank(String text) {
            return text == null || text.isBlank();
        }
    }
}
