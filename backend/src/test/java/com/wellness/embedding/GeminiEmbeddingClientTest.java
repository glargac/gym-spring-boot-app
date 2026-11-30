package com.wellness.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.wellness.llm.LlmProperties;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The adapter against an in-process HTTP server that PLAYS Gemini: no real provider, no key, no cost. */
class GeminiEmbeddingClientTest {

    private static final String SECRET_KEY = "test-key-never-log-me-123";

    private HttpServer server;
    private final List<String> paths = Collections.synchronizedList(new ArrayList<>());
    private final List<String> bodies = Collections.synchronizedList(new ArrayList<>());
    private volatile String keyHeader;
    private volatile int status = 200;
    private volatile String fixedResponse; // null = answer correctly, one vector per request

    @BeforeEach
    void startFakeGemini() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            paths.add(exchange.getRequestURI().toString());
            keyHeader = exchange.getRequestHeaders().getFirst("x-goog-api-key");
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            bodies.add(body);
            String response = fixedResponse != null ? fixedResponse : correctAnswer(body);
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

    private GeminiEmbeddingClient client() {
        return new GeminiEmbeddingClient(new LlmProperties.Gemini(SECRET_KEY, null,
                "http://localhost:" + server.getAddress().getPort(), Duration.ofSeconds(3), null, null));
    }

    @Test
    void sendsDocumentsInTheModelsFormatWithTheKeyInAHeader() throws Exception {
        client().embedDocuments(List.of(new EmbeddingDocument("Protein", "Eat beans."), new EmbeddingDocument(null, "Drink water.")));

        assertThat(paths).containsExactly("/v1beta/models/gemini-embedding-2:batchEmbedContents");
        assertThat(keyHeader).isEqualTo(SECRET_KEY);
        assertThat(bodies.getFirst()).contains(
                "\"model\":\"models/gemini-embedding-2\"", "\"outputDimensionality\":768",
                "title: Protein | text: Eat beans.", "title: none | text: Drink water.").doesNotContain("taskType");
    }

    @Test
    void sendsAQueryWithTheSearchPrefix() throws Exception {
        float[] vector = client().embedQuery("vegan breakfast");

        assertThat(vector).hasSize(768);
        assertThat(bodies.getFirst()).contains("task: search result | query: vegan breakfast");
    }

    @Test
    void splitsLargeInputsIntoBatchesAndKeepsTheOrder() throws Exception {
        List<EmbeddingDocument> documents = IntStream.range(0, 120)
                .mapToObj(i -> new EmbeddingDocument(null, "chunk " + i))
                .toList();

        List<float[]> vectors = client().embedDocuments(documents);

        assertThat(paths).hasSize(3); // 50 + 50 + 20
        assertThat(vectors).hasSize(120);
        assertThat(vectors.get(0)[0]).isEqualTo(1f); // the stub puts "chunk number + 1" in the first position
        assertThat(vectors.get(119)[0]).isEqualTo(120f);
    }

    @Test
    void aProviderErrorRevealsNeitherTheBodyNorTheKey() {
        status = 429;
        fixedResponse = "{\"error\":{\"message\":\"quota exceeded for my private text\"}}";

        assertThatThrownBy(() -> client().embedQuery("my private text"))
                .isInstanceOf(EmbeddingException.class)
                .hasMessageContaining("HTTP status 429")
                .hasMessageNotContaining("quota").hasMessageNotContaining("private").hasMessageNotContaining(SECRET_KEY);
    }

    @Test
    void wrongAnswersAreFailuresNotRowsForTheDatabase() {
        for (String bad : new String[] {
                "{}",
                "{\"embeddings\":[]}",
                "{\"embeddings\":[{\"values\":[1,2,3]}]}",                       // wrong length
                answerWith("0"),                                                  // zero vector
                answerWith("\"x\"")}) {                                           // not numbers
            fixedResponse = bad;
            assertThatThrownBy(() -> client().embedQuery("q")).isInstanceOf(EmbeddingException.class);
        }
    }

    @Test
    void refusesTextTheServiceWouldSilentlyCut() {
        assertThatThrownBy(() -> client().embedQuery("a".repeat(8_001)))
                .isInstanceOf(EmbeddingException.class).hasMessageContaining("too long");
        assertThat(paths).isEmpty();
    }

    @Test
    void withoutAKeyTheAppGetsAnHonestUnavailableClient() {
        var none = new UnavailableEmbeddingClient();

        assertThat(none.isAvailable()).isFalse();
        assertThatThrownBy(() -> none.embedQuery("q")).isInstanceOf(EmbeddingException.class);
    }

    private static String answerWith(String value) {
        return "{\"embeddings\":[{\"values\":[" + String.join(",", Collections.nCopies(768, value)) + "]}]}";
    }

    private static String correctAnswer(String requestBody) {
        var requests = JsonMapper.shared().readTree(requestBody).path("requests");
        return IntStream.range(0, requests.size())
                .mapToObj(i -> {
                    String text = requests.get(i).path("content").path("parts").path(0).path("text").asString("");
                    String digits = text.replaceAll("^.*chunk ", "");
                    int first = digits.matches("\\d+") ? Integer.parseInt(digits) + 1 : 1;
                    return "{\"values\":[" + first + "," + String.join(",", Collections.nCopies(767, "0")) + "]}";
                })
                .collect(Collectors.joining(",", "{\"embeddings\":[", "]}"));
    }
}
