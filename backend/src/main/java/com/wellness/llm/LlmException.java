package com.wellness.llm;

/** Any problem talking to a model (not configured, network, timeout, quota, blocked, unreadable answer). The message is safe to log. */
public class LlmException extends Exception {

    public LlmException(String message) {
        super(message);
    }
}
