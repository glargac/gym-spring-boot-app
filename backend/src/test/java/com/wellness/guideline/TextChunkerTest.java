package com.wellness.guideline;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TextChunkerTest {

    private final TextChunker chunker = new TextChunker();

    @Test
    void shortTextIsOneChunkAndBlankTextIsNone() {
        assertThat(chunker.split("  Eat vegetables.  ")).containsExactly("Eat vegetables.");
        assertThat(chunker.split("   ")).isEmpty();
    }

    @Test
    void longTextIsCutAtSentenceEndsAndKeepsEverySentence() {
        List<String> sentences = IntStream.range(0, 100).mapToObj(i -> "Sentence number " + i + " is here.").toList();

        List<String> chunks = chunker.split(String.join(" ", sentences));

        assertThat(chunks).hasSizeGreaterThan(1).allSatisfy(c -> assertThat(c.length()).isLessThanOrEqualTo(TextChunker.MAX_CHARS));
        assertThat(chunks).allSatisfy(c -> assertThat(c).endsWith("here."));
        assertThat(sentences).allSatisfy(s -> assertThat(chunks).anyMatch(c -> c.contains(s)));
    }

    @Test
    void neighbouringChunksOverlap() {
        String text = IntStream.range(0, 400).mapToObj(i -> "w" + i).collect(Collectors.joining(" "));

        List<String> chunks = chunker.split(text);

        for (int i = 1; i < chunks.size(); i++) {
            String firstWord = chunks.get(i).split(" ")[0];
            assertThat(chunks.get(i - 1).split(" ")).contains(firstWord);
        }
    }

    @Test
    void prefersAParagraphBreakToASentenceBreak() {
        String first = "a ".repeat(250) + "end.";
        List<String> chunks = chunker.split(first + "\n\n" + "Next sentence. ".repeat(50));

        assertThat(chunks.getFirst()).isEqualTo(first);
    }

    @Test
    void textWithoutAnyBreakStillEndsAndNeverSplitsACharacter() {
        List<String> chunks = chunker.split("x" + "\uD83E\uDD57".repeat(2_000)); // a salad emoji is two Java chars

        assertThat(chunks).isNotEmpty().allSatisfy(c -> {
            assertThat(c.length()).isLessThanOrEqualTo(TextChunker.MAX_CHARS);
            assertThat(Character.isLowSurrogate(c.charAt(0))).isFalse();
            assertThat(Character.isHighSurrogate(c.charAt(c.length() - 1))).isFalse();
        });
    }

    @Test
    void removesTheNulCharacterPostgresCannotStore() {
        assertThat(chunker.split("be\u0000ans")).containsExactly("beans");
    }
}
