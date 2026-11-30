package com.wellness.guideline;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Cuts a document into pieces small enough to be about one thing. Each piece ends at the most natural break available
 * (paragraph, sentence, line, word) and the next one repeats the end of the previous one, so an idea that crosses a
 * boundary is still complete in at least one piece when it is shorter than the overlap.
 */
@Component
public class TextChunker {

    static final int MAX_CHARS = 800;   // well under the VARCHAR(2000) column and the model's input limit
    static final int OVERLAP = 150;
    private static final String[][] BREAKS = {{"\n\n"}, {". ", ".\n", "? ", "! "}, {"\n"}, {" "}};

    public List<String> split(String text) {
        // NUL cannot be stored in PostgreSQL text, and some PDFs produce it
        String clean = text.replace("\u0000", "").replace("\r\n", "\n").strip();
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < clean.length()) {
            int end = Math.min(start + MAX_CHARS, clean.length());
            if (end < clean.length()) {
                end = breakBefore(clean, start, end);
            }
            String chunk = clean.substring(start, end).strip();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            if (end == clean.length()) {
                break;
            }
            start = nextStart(clean, start, end);
        }
        return chunks;
    }

    /** The best break in the second half of the window; a break too early would produce tiny chunks. */
    private static int breakBefore(String text, int start, int end) {
        int earliest = start + MAX_CHARS / 2;
        for (String[] separators : BREAKS) {
            int best = -1;
            for (String separator : separators) {
                int at = text.lastIndexOf(separator, end - separator.length());
                if (at >= earliest) {
                    best = Math.max(best, at + separator.length());
                }
            }
            if (best > 0) {
                return best;
            }
        }
        // no break at all: cut hard, but never between the two halves of one character (emoji and the like)
        return Character.isHighSurrogate(text.charAt(end - 1)) ? end - 1 : end;
    }

    /** Steps back by the overlap, then forward to the start of a word. Always moves past the previous start. */
    private static int nextStart(String text, int previousStart, int end) {
        int from = Math.max(end - OVERLAP, previousStart + 1);
        for (int i = from; i < end; i++) {
            if (Character.isWhitespace(text.charAt(i - 1))) {
                return i;
            }
        }
        return Character.isLowSurrogate(text.charAt(from)) ? from + 1 : from;
    }
}
