package com.wellness.embedding;

import java.util.List;

/**
 * Port to "something that turns text into vectors". Like LlmClient, the application depends on this interface and not on
 * Gemini. Documents and queries have separate methods on purpose: many models encode the two differently, and HOW they
 * differ (a request field, a text prefix) is the adapter's business.
 */
public interface EmbeddingClient {

    /** Length of every vector; matches the VECTOR(768) column in V9. */
    int DIMENSIONS = 768;

    /** One vector per document, in the same order. All or nothing: any failure throws and no partial result is returned. */
    List<float[]> embedDocuments(List<EmbeddingDocument> documents) throws EmbeddingException;

    /** The vector used to search the stored documents. */
    float[] embedQuery(String text) throws EmbeddingException;

    /** Model id, stored next to every vector: vectors of different models must never be compared. */
    String model();

    /** False when no model is configured (no API key): callers skip retrieval instead of failing. */
    boolean isAvailable();
}
