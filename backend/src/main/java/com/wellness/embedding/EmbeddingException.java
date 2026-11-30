package com.wellness.embedding;

/** Any problem getting vectors (not configured, network, timeout, quota, unreadable answer). The message is safe to log. */
public class EmbeddingException extends Exception {

    public EmbeddingException(String message) {
        super(message);
    }
}
