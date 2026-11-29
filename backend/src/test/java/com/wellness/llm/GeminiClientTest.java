package com.wellness.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The adapter against a tiny in-process HTTP server that PLAYS Gemini. No real provider, no key, no cost. This is what
 * the LlmClient interface buys: the adapter is tested through the same seam the application uses.
 */
class GeminiClientTest {

    private static final String SECRET_KEY = "test-key-never-log-me-123";
    private static final String OK = """
            {"candidates":[{"content":{"parts":[{"text":"  Your plan is balanced.  "}]},"finishReason":"STOP"}]}""";

    private HttpServer server;
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> keyHeader = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String response = OK;
    private volatile long delayMillis = 0;

    @BeforeEach
    void startFakeGemini() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().toString());
            keyHeader.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private GeminiClient client(Duration timeout) {
        return new GeminiClient(new LlmProperties.Gemini(SECRET_KEY, "test-model", "http://localhost:" + server.getAddress().getPort(), timeout, null, null));
    }

    private GeminiClient client() {
        return client(Duration.ofSeconds(3));
    }

    @Test
    void sendsTheRequestInGeminisFormatWithTheKeyInAHeaderNotInTheUrl() throws Exception {
        String answer = client().generate(new LlmRequest("Follow the rules.", "PLAN DATA: three days"));

        assertThat(answer).isEqualTo("Your plan is balanced."); // trimmed
        assertThat(path.get()).isEqualTo("/v1beta/models/test-model:generateContent");
        assertThat(path.get()).doesNotContain(SECRET_KEY); // URLs end up in logs and proxies
        assertThat(keyHeader.get()).isEqualTo(SECRET_KEY);
        assertThat(body.get()).contains("\"systemInstruction\"", "Follow the rules.", "PLAN DATA: three days", "\"role\":\"user\"",
                "\"temperature\"", "\"maxOutputTokens\"");
    }

    @Test
    void theOutputLimitIsConfigurableAndTheThinkingSettingIsSentOnlyWhenAsked() throws Exception {
        // default: a generous limit (hidden thinking counts against it) and NO thinkingConfig field at all
        client().generate(new LlmRequest("sys", "data"));
        assertThat(body.get()).contains("\"maxOutputTokens\":4096").doesNotContain("thinkingConfig");

        var custom = new GeminiClient(new LlmProperties.Gemini(SECRET_KEY, "test-model",
                "http://localhost:" + server.getAddress().getPort(), Duration.ofSeconds(3), 8000, 0));
        custom.generate(new LlmRequest("sys", "data"));
        assertThat(body.get()).contains("\"maxOutputTokens\":8000", "\"thinkingConfig\"", "\"thinkingBudget\":0");
    }

    @Test
    void aTruncatedAnswerExplainsHowToFixTheLimit() {
        response = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"cut in the mid\"}]},\"finishReason\":\"MAX_TOKENS\"}]}";

        assertThatThrownBy(() -> client().generate(new LlmRequest("sys", "data")))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("MAX_TOKENS").hasMessageContaining("max-output-tokens")
                .hasMessageNotContaining("cut in the mid"); // the partial text is never shown or logged
    }

    @Test
    void aProviderErrorBecomesAnLlmExceptionThatRevealsNeitherTheBodyNorTheKey() {
        status = 429;
        response = "{\"error\":{\"message\":\"quota exceeded for PLAN DATA: three days\"}}";

        assertThatThrownBy(() -> client().generate(new LlmRequest("sys", "PLAN DATA: three days")))
                .isInstanceOf(LlmException.class)
                .hasMessageContaining("HTTP status 429")
                .hasMessageNotContaining("quota").hasMessageNotContaining("PLAN DATA").hasMessageNotContaining(SECRET_KEY);
    }

    @Test
    void blockedTruncatedAndEmptyAnswersAreFailuresNotTextToShow() {
        for (String bad : new String[] {
                "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}",
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"cut in the mid\"}]},\"finishReason\":\"MAX_TOKENS\"}]}",
                "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}",
                "{\"candidates\":[]}",
                "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"   \"}]},\"finishReason\":\"STOP\"}]}",
                "{}"}) {
            response = bad;
            assertThatThrownBy(() -> client().generate(new LlmRequest("sys", "data")))
                    .as("response %s", bad).isInstanceOf(LlmException.class);
        }
    }

    @Test
    void aSlowProviderTimesOutInsteadOfHoldingTheRequestForever() {
        delayMillis = 1_500;

        long started = System.nanoTime();
        assertThatThrownBy(() -> client(Duration.ofMillis(400)).generate(new LlmRequest("sys", "data")))
                .isInstanceOf(LlmException.class).hasMessageContaining("took too long");
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(1_400));
    }

    @Test
    void anUnreachableProviderIsAnLlmExceptionToo() {
        GeminiClient client = client();
        server.stop(0);

        assertThatThrownBy(() -> client.generate(new LlmRequest("sys", "data"))).isInstanceOf(LlmException.class);
    }

    @Test
    void thePropertiesNeverPrintTheKey() {
        var gemini = new LlmProperties.Gemini(SECRET_KEY, null, null, null, null, null);

        assertThat(gemini.toString()).doesNotContain(SECRET_KEY).contains("apiKey=***");
        assertThat(new LlmProperties.Gemini(null, null, null, null, null, null).toString()).contains("(not set)");
        assertThat(gemini.model()).isEqualTo("gemini-2.5-flash"); // sensible defaults
        assertThat(gemini.timeout()).isEqualTo(Duration.ofSeconds(20));
        assertThat(gemini.maxOutputTokens()).isEqualTo(4096);
        assertThat(gemini.thinkingBudget()).isNull();
        assertThat(gemini.configured()).isTrue();
    }

    @Test
    void withoutAKeyTheAppGetsAnHonestUnavailableClient() {
        var none = new UnavailableLlmClient();

        assertThat(none.isAvailable()).isFalse();
        assertThatThrownBy(() -> none.generate(new LlmRequest("s", "d"))).isInstanceOf(LlmException.class);
    }
}
