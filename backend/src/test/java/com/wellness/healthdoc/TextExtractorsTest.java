package com.wellness.healthdoc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wellness.support.Pdfs;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Plain unit tests (no Spring): the extractors only depend on bytes, which is what makes them easy to test. */
class TextExtractorsTest {

    private final PdfTextExtractor pdf = new PdfTextExtractor();
    private final PlainTextExtractor plain = new PlainTextExtractor();

    // ---------------------------------------------- PDF ----------------------------------------------

    @Test
    void readsTheTextLayerOfAPdf() throws Exception {
        byte[] file = Pdfs.withText("Invented check-up", "Blood pressure: 118/76", "Note: lower back injury");

        assertThat(pdf.supports(file)).isTrue();
        assertThat(pdf.extract(file)).contains("Invented check-up", "Blood pressure: 118/76", "lower back injury");
    }

    @Test
    void aPdfWithoutTextIsRejectedWithAnExplanationAboutOcr() {
        assertThatThrownBy(() -> pdf.extract(Pdfs.blank()))
                .isInstanceOf(ExtractionException.class).hasMessageContaining("OCR");
    }

    @Test
    void aPasswordProtectedPdfIsRejected() {
        assertThatThrownBy(() -> pdf.extract(Pdfs.passwordProtected("secret")))
                .isInstanceOf(ExtractionException.class).hasMessageContaining("password");
    }

    @Test
    void tooManyPagesAreRefusedBeforeAnyTextIsExtracted() {
        assertThatThrownBy(() -> pdf.extract(Pdfs.pages(PdfTextExtractor.MAX_PAGES + 1)))
                .isInstanceOf(ExtractionException.class).hasMessageContaining("pages");
    }

    @Test
    void aDamagedPdfGivesAGenericMessageThatDoesNotQuoteTheFile() {
        byte[] damaged = "%PDF-1.7\nthis is not really a pdf, patient has diabetes".getBytes(StandardCharsets.UTF_8);

        assertThat(pdf.supports(damaged)).isTrue(); // the magic bytes are right...
        assertThatThrownBy(() -> pdf.extract(damaged)) // ...but parsing fails
                .isInstanceOf(ExtractionException.class)
                .hasMessageContaining("could not be read")
                .hasMessageNotContaining("diabetes");
    }

    @Test
    void aFileIsNotAPdfJustBecauseOfItsNameOnlyTheBytesDecide() {
        assertThat(pdf.supports("hello".getBytes(StandardCharsets.UTF_8))).isFalse();
        assertThat(pdf.supports(new byte[0])).isFalse();
        assertThat(pdf.supports(new byte[] {'%', 'P'})).isFalse();
    }

    // ---------------------------------------------- plain text ----------------------------------------------

    @Test
    void readsUtf8TextAndNormalisesLineEndingsAndTheByteOrderMark() throws Exception {
        byte[] file = "﻿Weight: 70 kg\r\nAllergy: nuts\r\n".getBytes(StandardCharsets.UTF_8);

        assertThat(plain.supports(file)).isTrue();
        assertThat(plain.extract(file)).isEqualTo("Weight: 70 kg\nAllergy: nuts");
    }

    @Test
    void keepsAccentedCharactersIntact() throws Exception {
        assertThat(plain.extract("Lesión de rodilla, médico: Núñez".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo("Lesión de rodilla, médico: Núñez");
    }

    @Test
    void binaryDataAndInvalidUtf8AreNotTreatedAsText() {
        byte[] random = new byte[256];
        new Random(42).nextBytes(random);
        byte[] withNul = {'a', 'b', 0, 'c'};
        byte[] latin1 = "café".getBytes(StandardCharsets.ISO_8859_1); // invalid as UTF-8

        assertThat(plain.supports(random)).isFalse();
        assertThat(plain.supports(withNul)).isFalse();
        assertThat(plain.supports(latin1)).isFalse();
        assertThat(plain.supports(new byte[0])).isFalse();
    }

    @Test
    void aFileOfOnlyWhitespaceHasNoText() {
        assertThatThrownBy(() -> plain.extract("   \n\t ".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(ExtractionException.class);
    }

    @Test
    void textLongerThanTheLimitIsRefused() {
        byte[] huge = "a".repeat(TextExtractor.MAX_CHARS + 1).getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> plain.extract(huge))
                .isInstanceOf(ExtractionException.class).hasMessageContaining("too much text");
    }

    @Test
    void aPdfIsNeverMistakenForText() {
        // %PDF-1.7 is valid UTF-8, so ORDER matters: the PDF extractor is tried first (@Order(1)). This documents the
        // overlap: plain text would accept a damaged PDF's bytes if nothing claimed them first.
        assertThat(plain.supports("%PDF-1.7 plain looking".getBytes(StandardCharsets.UTF_8))).isTrue();
        assertThat(pdf.supports("%PDF-1.7 plain looking".getBytes(StandardCharsets.UTF_8))).isTrue();
    }
}
