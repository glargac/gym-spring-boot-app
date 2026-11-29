package com.wellness.healthfact;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Rule-based extractor: keywords and patterns in English and Spanish, no AI and no network.
 *
 * Honest limits: it knows only the words listed below, it reads a sentence at a time, and its negation check is a
 * simple look-back ("no", "not", "without", "sin"...). It WILL miss things and occasionally suggest something wrong,
 * which is exactly why every result is only a PROPOSAL that the user confirms, edits or rejects.
 * An LLM-based extractor can later be added next to this one behind the same {@link FactExtractor} interface.
 */
@Component
@Order(1)
public class KeywordFactExtractor implements FactExtractor {

    private static final int MAX_FACTS = 50;
    private static final int MAX_DETAIL = 255;
    private static final int NEGATION_WINDOW = 25;

    // Unicode flags so \b and \w also understand accented letters (lesión, rodilla, muñeca).
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;

    private static Pattern p(String regex) {
        return Pattern.compile(regex, FLAGS);
    }

    /** Order matters only for the special case in areasIn(). */
    private static final Map<BodyArea, Pattern> AREAS = new LinkedHashMap<>();

    static {
        AREAS.put(BodyArea.UPPER_BACK, p("upper back|thoracic|espalda alta|dorsal"));
        // "spinal"/"spine" are assigned to the lower back: the most common case, and the user reviews it anyway.
        AREAS.put(BodyArea.LOWER_BACK, p("lower back|lumbar|\\bl[1-5]\\s*[-–]\\s*[ls][1-5]\\b|spinal|spine|back (?:pain|injury|problems?)"
                + "|disc (?:protrusion|herniation|bulge)|espalda baja|columna|dolor de espalda"));
        AREAS.put(BodyArea.NECK, p("\\bneck\\b|cervical|cuello"));
        AREAS.put(BodyArea.SHOULDER, p("shoulder|rotator cuff|hombro"));
        AREAS.put(BodyArea.ELBOW, p("elbow|\\bcodo\\b"));
        AREAS.put(BodyArea.WRIST, p("wrist|muñeca"));
        AREAS.put(BodyArea.HIP, p("\\bhip\\b|cadera"));
        AREAS.put(BodyArea.KNEE, p("knee|rodilla|\\bacl\\b|menisc|menisco"));
        AREAS.put(BodyArea.ANKLE, p("ankle|tobillo"));
    }

    private static final Pattern INJURY_TRIGGER = p("\\b(?:injur\\w*|tear|torn|rupture\\w*|fracture\\w*|sprain\\w*|strain\\w*|pain\\w*"
            + "|herniat\\w*|protrusion|bulg\\w*|tendin\\w*|surgery|dislocat\\w*|lesión|lesiones|lesion|desgarro|rotura|fractura"
            + "|esguince|dolor|hernia|protrusión|cirugía|operad[oa])\\b");

    private static final Pattern RESTRICTION_TRIGGER = p("\\b(?:avoid|do not|don't|should not|must not|not recommended|restricted?"
            + "|no (?:heavy|high[- ]impact)|evitar|evite|no debe|restricción)\\b");

    /** A restriction with no body area is only kept when it names a kind of effort ("avoid heavy lifting"). */
    private static final Pattern ACTIVITY = p("\\b(?:heavy|lifting|loading|impact|jump\\w*|running|squat\\w*|deadlift\\w*|overhead"
            + "|levant\\w*|salt\\w*|correr|impacto|peso)\\b");

    private static final Pattern CONDITION = p("\\b(?:hypertension|high blood pressure|diabetes|asthma|high cholesterol"
            + "|hypercholesterolemia|arrhythmia|hipertensión|asma|colesterol alto)\\b");

    private static final Pattern ALLERGY = p("\\b(?:allerg\\w*|alergia\\w*|alérgic\\w*)\\b");

    private static final Pattern NEGATION = p("\\b(?:no|not|without|denies|negative for|sin|ningún|ninguna)\\b");

    private static final Pattern LDL_OR_HDL = p("\\b[lh]dl\\b");

    /** One kind of lab value: how to find it in a line and how to print what was found. */
    private record Measurement(String label, Pattern pattern, Function<Matcher, String> value, boolean skipIfLdlHdl) {}

    private static final List<Measurement> MEASUREMENTS = List.of(
            new Measurement("Blood pressure",
                    p("(?:blood pressure|presión arterial|\\bBP\\b)\\D{0,25}?(\\d{2,3})\\s*/\\s*(\\d{2,3})"),
                    m -> m.group(1) + "/" + m.group(2) + " mmHg", false),
            new Measurement("Total cholesterol", p("(?:cholesterol|colesterol)\\D{0,20}?(\\d{2,3})"),
                    m -> m.group(1) + " mg/dL", true),
            new Measurement("LDL cholesterol", p("\\bLDL\\b\\D{0,25}?(\\d{2,3})"), m -> m.group(1) + " mg/dL", false),
            new Measurement("Fasting glucose", p("(?:glucose|glucosa|glicemia)\\D{0,20}?(\\d{2,3})"),
                    m -> m.group(1) + " mg/dL", false),
            new Measurement("Resting heart rate",
                    p("(?:heart rate|frecuencia cardíaca|\\bpulse\\b|\\bpulso\\b)\\D{0,20}?(\\d{2,3})"),
                    m -> m.group(1) + " bpm", false));

    @Override
    public List<ProposedFact> extract(String text) {
        // LinkedHashMap keeps document order and the key removes duplicates (the same injury mentioned twice).
        Map<String, ProposedFact> found = new LinkedHashMap<>();
        if (text == null || text.isBlank()) {
            return List.of();
        }
        for (String rawLine : text.split("\\R")) {
            String line = cleanLine(rawLine);
            if (line.isBlank()) {
                continue;
            }
            measurements(line, found);
            for (String sentence : line.split("(?<=[.!?])\\s+")) {
                sentenceFacts(sentence.strip(), found);
            }
            if (found.size() >= MAX_FACTS) {
                break;
            }
        }
        return new ArrayList<>(found.values()).subList(0, Math.min(found.size(), MAX_FACTS));
    }

    private void measurements(String line, Map<String, ProposedFact> out) {
        boolean mentionsLdlOrHdl = LDL_OR_HDL.matcher(line).find();
        for (Measurement spec : MEASUREMENTS) {
            if (spec.skipIfLdlHdl() && mentionsLdlOrHdl) {
                continue; // "LDL cholesterol" must not also be reported as the total
            }
            Matcher m = spec.pattern().matcher(line);
            if (m.find()) {
                // The label says what it is; the detail is the evidence. Show the line as written (it carries the doctor's
                // wording, for example "borderline high"), and only prefix the value when the line does not already contain it.
                String value = spec.value().apply(m);
                String evidence = shorten(line, MAX_DETAIL - value.length() - 4);
                String detail = line.contains(value) ? shorten(line, MAX_DETAIL) : value + " \u2014 " + evidence;
                add(out, new ProposedFact(FactCategory.MEASUREMENT, null, spec.label(), shorten(detail, MAX_DETAIL)));
            }
        }
    }

    private void sentenceFacts(String sentence, Map<String, ProposedFact> out) {
        Set<BodyArea> areas = areasIn(sentence);

        if (hasNonNegated(INJURY_TRIGGER, sentence)) {
            for (BodyArea area : areas) {
                add(out, new ProposedFact(FactCategory.INJURY, area, area.displayName() + " injury or pain", shorten(sentence, MAX_DETAIL)));
            }
        }

        if (RESTRICTION_TRIGGER.matcher(sentence).find()) {
            if (!areas.isEmpty()) {
                for (BodyArea area : areas) {
                    add(out, new ProposedFact(FactCategory.RESTRICTION, area, area.displayName() + " restriction", shorten(sentence, MAX_DETAIL)));
                }
            } else if (ACTIVITY.matcher(sentence).find()) {
                add(out, new ProposedFact(FactCategory.RESTRICTION, BodyArea.GENERAL, "General restriction", shorten(sentence, MAX_DETAIL)));
            }
        }

        Matcher condition = CONDITION.matcher(sentence);
        while (condition.find()) {
            if (!isNegated(sentence, condition.start())) {
                add(out, new ProposedFact(FactCategory.CONDITION, null, capitalise(condition.group()), shorten(sentence, MAX_DETAIL)));
            }
        }

        if (hasNonNegated(ALLERGY, sentence)) {
            add(out, new ProposedFact(FactCategory.ALLERGY, null, "Allergy", shorten(sentence, MAX_DETAIL)));
        }
    }

    /** All body areas named in the sentence. */
    private Set<BodyArea> areasIn(String sentence) {
        Set<BodyArea> areas = new LinkedHashSet<>();
        for (Map.Entry<BodyArea, Pattern> entry : AREAS.entrySet()) {
            if (entry.getValue().matcher(sentence).find()) {
                areas.add(entry.getKey());
            }
        }
        // "upper back pain" also contains "back pain", which the lower-back rule would match: keep the more specific one.
        if (areas.contains(BodyArea.UPPER_BACK)) {
            areas.remove(BodyArea.LOWER_BACK);
        }
        return areas;
    }

    /** True if the pattern occurs at least once WITHOUT a negation shortly before it ("no ligament tear" does not count). */
    private boolean hasNonNegated(Pattern pattern, String sentence) {
        Matcher m = pattern.matcher(sentence);
        while (m.find()) {
            if (!isNegated(sentence, m.start())) {
                return true;
            }
        }
        return false;
    }

    private boolean isNegated(String sentence, int matchStart) {
        String before = sentence.substring(Math.max(0, matchStart - NEGATION_WINDOW), matchStart);
        return NEGATION.matcher(before).find();
    }

    private static void add(Map<String, ProposedFact> out, ProposedFact fact) {
        out.putIfAbsent(fact.category() + "|" + fact.bodyArea() + "|" + fact.label(), fact);
    }

    /** Strips list bullets ("- ", "* ", "• ") and surrounding spaces. */
    private static String cleanLine(String raw) {
        return raw.strip().replaceFirst("^[-*•]\\s*", "");
    }

    private static String shorten(String text, int max) {
        String clean = text.strip();
        return clean.length() <= max ? clean : clean.substring(0, max - 1) + "…";
    }

    private static String capitalise(String text) {
        String lower = text.strip().toLowerCase();
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
