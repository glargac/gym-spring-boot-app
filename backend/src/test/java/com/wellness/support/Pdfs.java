package com.wellness.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/** Builds small PDFs in memory so no binary fixture has to be committed (and no real health document is ever needed). */
public final class Pdfs {

    private Pdfs() {}

    /** One page with the given lines of (ASCII) text. */
    public static byte[] withText(String... lines) {
        return build(1, lines, false);
    }

    /** n pages, each with a line of text. */
    public static byte[] pages(int count) {
        return build(count, new String[] {"page text"}, false);
    }

    /** A page with no text at all: what a scanned document looks like to a text extractor. */
    public static byte[] blank() {
        return build(1, new String[0], false);
    }

    /** Needs a password to open. */
    public static byte[] passwordProtected(String... lines) {
        return build(1, lines, true);
    }

    private static byte[] build(int pageCount, String[] lines, boolean encrypt) {
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < pageCount; i++) {
                PDPage page = new PDPage();
                document.addPage(page);
                if (lines.length > 0) {
                    try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                        content.beginText();
                        content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        content.setLeading(15f);
                        content.newLineAtOffset(50, 700);
                        for (String line : lines) {
                            content.showText(line);
                            content.newLine();
                        }
                        content.endText();
                    }
                }
            }
            if (encrypt) {
                StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-pass", "user-pass", new AccessPermission());
                policy.setEncryptionKeyLength(128);
                document.protect(policy);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
