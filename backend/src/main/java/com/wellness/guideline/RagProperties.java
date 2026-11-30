package com.wellness.guideline;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Bound from "app.rag.*".
 *
 * @param topK          most chunks handed to the model
 * @param minSimilarity chunks scoring lower are dropped, even if they are the best available. The right value depends on
 *                      the embedding model and the documents: measure it with the admin search endpoint.
 */
@ConfigurationProperties("app.rag")
public record RagProperties(Integer topK, Double minSimilarity) {

    public RagProperties {
        topK = topK == null ? 4 : topK;
        minSimilarity = minSimilarity == null ? 0.0 : minSimilarity;
        if (topK < 1 || topK > 20 || minSimilarity < -1 || minSimilarity > 1) {
            throw new IllegalArgumentException("app.rag: top-k must be 1..20 and min-similarity between -1 and 1");
        }
    }
}
