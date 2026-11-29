package com.wellness.llm;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bound from "app.llm.*". The API key comes from the git-ignored backend/config/secrets.yml or the GEMINI_API_KEY variable, never from a tracked file. */
@ConfigurationProperties("app.llm")
public record LlmProperties(Gemini gemini) {

    public LlmProperties {
        if (gemini == null) {
            gemini = new Gemini(null, null, null, null, null, null);
        }
    }

    /**
     * @param maxOutputTokens   upper limit on the length of the answer, INCLUDING the hidden "thinking" tokens that newer
     *                          models spend before writing. Too low and the answer is cut off (finishReason MAX_TOKENS).
     * @param thinkingBudget    optional cap on that hidden thinking; null = do not send the setting, the model decides.
     *                          Not every model accepts it (some use other settings), which is why it is opt-in.
     */
    public record Gemini(String apiKey, String model, String baseUrl, Duration timeout, Integer maxOutputTokens,
                         Integer thinkingBudget) {

        public Gemini {
            model = isBlank(model) ? "gemini-2.5-flash" : model;
            baseUrl = isBlank(baseUrl) ? "https://generativelanguage.googleapis.com" : baseUrl;
            timeout = timeout == null ? Duration.ofSeconds(20) : timeout;
            maxOutputTokens = maxOutputTokens == null || maxOutputTokens < 256 ? 4096 : maxOutputTokens;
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
