package com.wellness.llm;

/**
 * Port to "some language model". The application depends on THIS interface (Dependency Inversion), never on Gemini:
 * a different provider is a new adapter class and one line of configuration, and tests use a fake that needs no network.
 */
public interface LlmClient {

    /** The model's text answer. Throws LlmException on ANY failure so callers have exactly one failure path to handle. */
    String generate(LlmRequest request) throws LlmException;

    /** A short label of the model in use, for the UI ("gemini-2.5-flash") or "unavailable". Never contains secrets. */
    String name();

    /** False when no model is configured (no API key): callers skip the call instead of failing it. */
    boolean isAvailable();
}
