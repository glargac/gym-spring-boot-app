package com.wellness.explain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Never trust model output. Whatever comes back is checked by plain code before a person sees it.
 *
 * The problems returned are deliberately GENERIC strings: they are logged and may be turned into a reminder for the
 * model, so they must never repeat the offending text (for example the name of a removed exercise).
 */
@Component
public class ExplanationValidator {

    static final int MAX_CHARS = 1_500;

    private static final Pattern LINK = Pattern.compile("(?i)\\bhttps?://|\\bwww\\.");
    private static final Pattern MARKUP = Pattern.compile("<[a-zA-Z/!]");
    private static final Pattern MEDICAL = Pattern.compile("(?i)\\b(?:diagnos\\w*|prescri\\w*|dosage)\\b");

    /** @param removedExerciseNames exercises taken out for safety: the answer must not bring them back, even by name */
    public List<String> validate(String text, Collection<String> removedExerciseNames) {
        List<String> problems = new ArrayList<>();
        if (text == null || text.isBlank()) {
            problems.add("empty answer");
            return problems;
        }
        if (text.length() > MAX_CHARS) {
            problems.add("answer too long");
        }
        if (LINK.matcher(text).find() || MARKUP.matcher(text).find()) {
            problems.add("contains a link or markup");
        }
        if (MEDICAL.matcher(text).find()) {
            problems.add("contains medical wording");
        }
        if (mentionsAny(text, removedExerciseNames)) {
            problems.add("mentions an exercise that is not part of the plan");
        }
        return problems;
    }

    /** Unicode-aware, case-insensitive "whole word" search for any of the names. */
    boolean mentionsAny(String text, Collection<String> names) {
        return names.stream().anyMatch(name -> Pattern
                .compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(name.strip()) + "(?![\\p{L}\\p{N}])",
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(text).find());
    }
}
