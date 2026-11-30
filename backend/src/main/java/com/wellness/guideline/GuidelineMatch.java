package com.wellness.guideline;

/** A chunk found by the search. @param similarity cosine similarity: 1 = same direction, 0 = unrelated */
public record GuidelineMatch(long documentId, String title, int chunkIndex, String content, double similarity) {}
