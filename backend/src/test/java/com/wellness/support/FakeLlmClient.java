package com.wellness.support;

import com.wellness.llm.LlmClient;
import com.wellness.llm.LlmException;
import com.wellness.llm.LlmRequest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * A scripted language model for tests: no network, no key, no cost. Queue answers (a String) or failures (an
 * LlmException) with {@link #answer} / {@link #fail}; every request it receives is kept so a test can inspect exactly
 * what would have been sent to a provider.
 */
public class FakeLlmClient implements LlmClient {

    public boolean available = true;
    public final List<LlmRequest> requests = new ArrayList<>();
    private final Deque<Object> script = new ArrayDeque<>();

    public FakeLlmClient answer(String text) {
        script.addLast(text);
        return this;
    }

    public FakeLlmClient fail(String message) {
        script.addLast(new LlmException(message));
        return this;
    }

    public void reset() {
        available = true;
        requests.clear();
        script.clear();
    }

    @Override
    public String generate(LlmRequest request) throws LlmException {
        requests.add(request);
        Object next = script.pollFirst();
        if (next == null) {
            throw new LlmException("the fake model has nothing scripted");
        }
        if (next instanceof LlmException failure) {
            throw failure;
        }
        return (String) next;
    }

    @Override
    public String name() {
        return "fake-model";
    }

    @Override
    public boolean isAvailable() {
        return available;
    }
}
