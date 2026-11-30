package com.wellness.embedding;

/** A piece of text to be stored and searched later. @param title optional context for the model; may be null */
public record EmbeddingDocument(String title, String text) {

    public EmbeddingDocument {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("An embedding document needs text");
        }
    }
}
