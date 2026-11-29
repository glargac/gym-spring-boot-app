package com.wellness.healthdoc;

/**
 * Strategy: one way of turning uploaded bytes into text. The processor receives every implementation
 * (ordered by @Order) and uses the first one whose supports() says yes, so adding a format (say .docx)
 * is a new class and nothing else changes (Open/Closed).
 *
 * supports() looks at the CONTENT, never at the filename or the client's Content-Type header: both are
 * chosen by whoever uploads the file, so trusting them is how disguised files get in.
 */
public interface TextExtractor {

    /** Cheap check on the first bytes; must not parse the whole file. */
    boolean supports(byte[] content);

    /** Heavy work. Returns non-blank text or throws an ExtractionException with a user-safe message. */
    String extract(byte[] content) throws ExtractionException;

    /** Longest text we keep; matches the VARCHAR(100000) column. */
    int MAX_CHARS = 100_000;
}
