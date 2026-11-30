package com.wellness.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.wellness.embedding.EmbeddingClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Guard: the tests must never use a real AI key, even if the developer has put one in backend/config/secrets.yml or in
 * the GEMINI_API_KEY variable. The build blanks both (see the surefire settings in pom.xml), and this test fails
 * loudly if someone ever removes that protection, instead of silently spending money on every test run.
 */
@SpringBootTest
class SecretsFileGuardTest {

    @Autowired LlmProperties properties;
    @Autowired LlmClient client;
    @Autowired EmbeddingClient embeddings;

    @Test
    void theTestRunNeverHasAnAIKey() {
        assertThat(properties.gemini().configured()).as("an API key leaked into the test run").isFalse();
        assertThat(client.isAvailable()).isFalse();
        assertThat(client).isInstanceOf(UnavailableLlmClient.class);
        assertThat(embeddings.isAvailable()).isFalse();
    }
}
