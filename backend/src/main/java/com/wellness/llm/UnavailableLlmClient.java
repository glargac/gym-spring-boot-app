package com.wellness.llm;

/** Used when there is no API key. Null Object pattern: callers get a real object that says "no" instead of checking for null. */
public class UnavailableLlmClient implements LlmClient {

    @Override
    public String generate(LlmRequest request) throws LlmException {
        throw new LlmException("No language model is configured (GEMINI_API_KEY is not set)");
    }

    @Override
    public String name() {
        return "unavailable";
    }

    @Override
    public boolean isAvailable() {
        return false;
    }
}
