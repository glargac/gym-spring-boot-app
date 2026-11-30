package com.wellness.embedding;

import java.util.List;

/** Used when there is no API key (Null Object pattern). */
public class UnavailableEmbeddingClient implements EmbeddingClient {

    private static final String REASON = "No embedding model is configured (no API key)";

    @Override
    public List<float[]> embedDocuments(List<EmbeddingDocument> documents) throws EmbeddingException {
        throw new EmbeddingException(REASON);
    }

    @Override
    public float[] embedQuery(String text) throws EmbeddingException {
        throw new EmbeddingException(REASON);
    }

    @Override
    public String model() {
        return "unavailable";
    }

    @Override
    public boolean isAvailable() {
        return false;
    }
}
