package com.wellness.embedding;

import com.wellness.llm.LlmProperties;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Adapter for Gemini embeddings (batchEmbedContents). A single query is sent as a batch of one, so there is only one
 * request and response shape to maintain.
 *
 * Tests use a local stub. The request and response format was also checked once against the live service (2026-11-30).
 *
 * The model is a constant, not a setting, because the text format below belongs to THIS model (older models take a
 * "taskType" field instead). Changing it also means embedding every stored document again.
 */
public class GeminiEmbeddingClient implements EmbeddingClient {

    static final String MODEL = "gemini-embedding-2";
    static final int BATCH_SIZE = 50; // a batch of this size was accepted live; the maximum is not documented
    /** The service silently cuts over-long input (8192 tokens). Refusing early is better than a half-embedded text. */
    static final int MAX_CHARS = 8_000;

    private final RestClient http;

    public GeminiEmbeddingClient(LlmProperties.Gemini config) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(config.timeout()).build());
        factory.setReadTimeout(config.timeout());
        this.http = RestClient.builder()
                .baseUrl(config.baseUrl())
                .defaultHeader("x-goog-api-key", config.apiKey()) // header, never the URL
                .requestFactory(factory)
                .build();
    }

    @Override
    public List<float[]> embedDocuments(List<EmbeddingDocument> documents) throws EmbeddingException {
        List<String> texts = documents.stream()
                .map(d -> "title: " + titleOf(d) + " | text: " + d.text())
                .toList();
        List<float[]> vectors = new ArrayList<>(texts.size());
        for (int from = 0; from < texts.size(); from += BATCH_SIZE) {
            vectors.addAll(embed(texts.subList(from, Math.min(from + BATCH_SIZE, texts.size()))));
        }
        return vectors;
    }

    @Override
    public float[] embedQuery(String text) throws EmbeddingException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A query needs text");
        }
        return embed(List.of("task: search result | query: " + text)).getFirst();
    }

    private static String titleOf(EmbeddingDocument document) {
        return document.title() == null || document.title().isBlank() ? "none" : document.title().strip();
    }

    private List<float[]> embed(List<String> texts) throws EmbeddingException {
        if (texts.stream().anyMatch(t -> t.length() > MAX_CHARS)) {
            throw new EmbeddingException("A text is too long to embed (limit " + MAX_CHARS + " characters)");
        }
        List<Map<String, Object>> requests = texts.stream()
                .map(t -> Map.<String, Object>of(
                        "model", "models/" + MODEL,
                        "content", Map.of("parts", List.of(Map.of("text", t))),
                        "outputDimensionality", DIMENSIONS))
                .toList();

        JsonNode root;
        try {
            root = http.post()
                    .uri("/v1beta/models/{model}:batchEmbedContents", MODEL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("requests", requests))
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            // never the response body: it can echo the text that was sent
            throw new EmbeddingException("The embedding service answered with HTTP status " + e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            throw new EmbeddingException("The embedding service could not be reached or took too long to answer");
        } catch (RestClientException e) {
            throw new EmbeddingException("The embedding service request failed");
        }
        return vectorsOf(root, texts.size());
    }

    /** Checks count, length and content: a wrong answer must fail here, not become a bad row in the database. */
    private static List<float[]> vectorsOf(JsonNode root, int expected) throws EmbeddingException {
        if (root == null || root.path("embeddings").size() != expected) {
            throw new EmbeddingException("The embedding service did not return one vector per text");
        }
        List<float[]> vectors = new ArrayList<>(expected);
        for (JsonNode embedding : root.path("embeddings")) {
            JsonNode values = embedding.path("values");
            if (values.size() != DIMENSIONS) {
                throw new EmbeddingException("The embedding service returned " + values.size() + " dimensions instead of " + DIMENSIONS);
            }
            float[] vector = new float[DIMENSIONS];
            boolean allZero = true;
            for (int i = 0; i < DIMENSIONS; i++) {
                JsonNode value = values.get(i);
                if (!value.isNumber()) {
                    throw new EmbeddingException("The embedding service returned a vector that is not numeric");
                }
                vector[i] = (float) value.asDouble();
                allZero &= vector[i] == 0f;
            }
            if (allZero) { // cosine distance is undefined for a zero vector
                throw new EmbeddingException("The embedding service returned an empty vector");
            }
            vectors.add(vector);
        }
        return vectors;
    }

    @Override
    public String model() {
        return MODEL;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }
}
