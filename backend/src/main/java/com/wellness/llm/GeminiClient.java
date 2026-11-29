package com.wellness.llm;

import java.net.http.HttpClient;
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
 * Adapter for Google's Gemini API (generateContent). It is the ONLY class that knows Gemini's request and response
 * shapes; everything else talks to {@link LlmClient}.
 *
 * Security notes:
 *  - the API key travels in the "x-goog-api-key" HEADER, never in the URL (URLs end up in logs and proxies);
 *  - error messages never include the response body or the exception text, which could echo the prompt or the key;
 *  - both connect and read timeouts are set, so a slow provider cannot hold a request thread forever.
 */
public class GeminiClient implements LlmClient {

    private static final int MAX_OUTPUT_TOKENS = 1024;

    private final RestClient http;
    private final String model;

    public GeminiClient(LlmProperties.Gemini config) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(config.timeout()).build());
        factory.setReadTimeout(config.timeout());
        this.model = config.model();
        this.http = RestClient.builder()
                .baseUrl(config.baseUrl())
                .defaultHeader("x-goog-api-key", config.apiKey())
                .requestFactory(factory)
                .build();
    }

    @Override
    public String generate(LlmRequest request) throws LlmException {
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", request.systemInstruction()))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", request.userPrompt())))),
                // low temperature: we want a faithful, steady description of the plan, not creativity
                "generationConfig", Map.of("temperature", 0.3, "maxOutputTokens", MAX_OUTPUT_TOKENS));

        JsonNode root;
        try {
            root = http.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw new LlmException("The AI service answered with HTTP status " + e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            throw new LlmException("The AI service could not be reached or took too long to answer");
        } catch (RestClientException e) {
            throw new LlmException("The AI service request failed");
        }
        return textOf(root);
    }

    /** Pulls the answer out of Gemini's response and treats anything unusual (blocked, empty, truncated) as a failure. */
    private static String textOf(JsonNode root) throws LlmException {
        if (root == null || root.isMissingNode()) {
            throw new LlmException("The AI service returned an empty response");
        }
        if (!root.path("promptFeedback").path("blockReason").asString("").isEmpty()) {
            throw new LlmException("The AI service blocked the request");
        }
        JsonNode candidate = root.path("candidates").path(0);
        String finishReason = candidate.path("finishReason").asString("");
        if (!finishReason.isEmpty() && !finishReason.equals("STOP")) {
            // SAFETY, RECITATION, MAX_TOKENS...: the text may be missing or cut in the middle of a sentence
            throw new LlmException("The AI service did not finish the answer (" + finishReason + ")");
        }
        String text = candidate.path("content").path("parts").path(0).path("text").asString("").strip();
        if (text.isEmpty()) {
            throw new LlmException("The AI service returned no text");
        }
        return text;
    }

    @Override
    public String name() {
        return model;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }
}
