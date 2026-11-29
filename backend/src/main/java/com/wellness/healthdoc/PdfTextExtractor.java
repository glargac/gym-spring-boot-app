package com.wellness.healthdoc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Reads the text layer of a PDF. It does NOT do OCR: a scanned page is just a picture and yields no text. */
@Component
@Order(1)
public class PdfTextExtractor implements TextExtractor {

    static final int MAX_PAGES = 50;
    private static final byte[] MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    @Override
    public boolean supports(byte[] content) {
        if (content.length < MAGIC.length) {
            return false;
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (content[i] != MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String extract(byte[] content) throws ExtractionException {
        try (PDDocument document = Loader.loadPDF(content)) {
            // Cap the work before doing it: a hostile PDF can claim thousands of pages.
            if (document.getNumberOfPages() > MAX_PAGES) {
                throw new ExtractionException("The PDF has more than " + MAX_PAGES + " pages");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true); // reading order, which matters for tables in lab reports
            String text = stripper.getText(document).strip();
            if (text.isBlank()) {
                throw new ExtractionException("No text found. Scanned documents need OCR, which is not supported yet");
            }
            if (text.length() > MAX_CHARS) {
                throw new ExtractionException("The document has too much text (limit " + MAX_CHARS + " characters)");
            }
            return text;
        } catch (InvalidPasswordException e) {
            throw new ExtractionException("The PDF is password-protected");
        } catch (IOException | RuntimeException e) {
            // Deliberately generic: library messages can quote parts of the file.
            throw new ExtractionException("The PDF could not be read (damaged or unsupported)");
        }
    }
}
