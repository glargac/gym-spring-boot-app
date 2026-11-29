package com.wellness.healthdoc;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** UTF-8 text files. Anything that is not clean text (binary data, other encodings) is rejected, not guessed. */
@Component
@Order(2)
public class PlainTextExtractor implements TextExtractor {

    @Override
    public boolean supports(byte[] content) {
        return decode(content) != null;
    }

    @Override
    public String extract(byte[] content) throws ExtractionException {
        String decoded = decode(content);
        if (decoded == null) {
            throw new ExtractionException("The file is not valid UTF-8 text");
        }
        String text = decoded.replace("﻿", "").replace("\r\n", "\n").strip(); // BOM and Windows line endings
        if (text.isBlank()) {
            throw new ExtractionException("The file has no text");
        }
        if (text.length() > MAX_CHARS) {
            throw new ExtractionException("The document has too much text (limit " + MAX_CHARS + " characters)");
        }
        return text;
    }

    /** Strict decode: REPORT makes malformed bytes an error instead of silently inserting replacement characters. */
    private static String decode(byte[] content) {
        if (content.length == 0) {
            return null;
        }
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
            // NUL and other control characters mean "binary file that happens to decode", not text.
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c < 0x20 && c != '\n' && c != '\r' && c != '\t') {
                    return null;
                }
            }
            return text;
        } catch (CharacterCodingException e) {
            return null;
        }
    }
}
