package com.wellness.support;

import com.wellness.embedding.EmbeddingClient;
import com.wellness.embedding.EmbeddingDocument;
import com.wellness.embedding.EmbeddingException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic stand-in for an embedding model: each word adds 1 to one of the 768 positions, so texts that share words
 * end up close. It knows nothing about MEANING ("car" and "automobile" are unrelated); it is for testing the plumbing,
 * not the quality of the search.
 */
public class FakeEmbeddingClient implements EmbeddingClient {

    public boolean available = true;
    public String failure; // set to make every call fail
    public final List<String> embedded = new ArrayList<>(); // everything that would have been sent to a provider

    public void reset() {
        available = true;
        failure = null;
        embedded.clear();
    }

    @Override
    public List<float[]> embedDocuments(List<EmbeddingDocument> documents) throws EmbeddingException {
        List<float[]> vectors = new ArrayList<>();
        for (EmbeddingDocument document : documents) {
            vectors.add(embed(document.title() == null ? document.text() : document.title() + " " + document.text()));
        }
        return vectors;
    }

    @Override
    public float[] embedQuery(String text) throws EmbeddingException {
        return embed(text);
    }

    private float[] embed(String text) throws EmbeddingException {
        if (failure != null) {
            throw new EmbeddingException(failure);
        }
        embedded.add(text);
        float[] vector = new float[DIMENSIONS];
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (!word.isEmpty()) {
                vector[Math.floorMod(word.hashCode(), DIMENSIONS)]++;
            }
        }
        return vector;
    }

    @Override
    public String model() {
        return "fake-embedding";
    }

    @Override
    public boolean isAvailable() {
        return available;
    }
}
