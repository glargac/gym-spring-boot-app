package com.wellness.healthfact;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Plain unit tests: the extractor is a pure function of text. All texts here are INVENTED. */
class KeywordFactExtractorTest {

    private final KeywordFactExtractor extractor = new KeywordFactExtractor();

    private static final String SAMPLE = """
            INVENTED SAMPLE: this is made-up data for testing, not a real medical report.

            Annual check-up summary
            Measurements
            - Blood pressure: 128/84 mmHg (slightly elevated, recheck in 3 months)
            - Resting heart rate: 68 bpm
            - Total cholesterol: 214 mg/dL (borderline high)
            - LDL cholesterol: 138 mg/dL
            - Fasting glucose: 94 mg/dL (normal)

            History and findings
            - Lower back injury (L4-L5 disc protrusion), diagnosed 2025. Avoid heavy spinal loading and deep forward bending under load.
            - Mild right knee pain after running, no ligament tear confirmed.
            - No known food allergies.

            Recommendations from the doctor
            - Low-impact cardio is preferred. Strengthen core and hip muscles gradually.
            - Reduce saturated fat and added sugar. Increase fibre.
            """;

    private List<ProposedFact> of(FactCategory category) {
        return extractor.extract(SAMPLE).stream().filter(f -> f.category() == category).toList();
    }

    private static boolean has(List<ProposedFact> facts, BodyArea area) {
        return facts.stream().anyMatch(f -> f.bodyArea() == area);
    }

    // ---------------------------------------------- the sample check-up ----------------------------------------------

    @Test
    void findsTheInjuriesWithTheirBodyAreas() {
        List<ProposedFact> injuries = of(FactCategory.INJURY);

        assertThat(injuries).extracting(ProposedFact::bodyArea).containsExactlyInAnyOrder(BodyArea.LOWER_BACK, BodyArea.KNEE);
        assertThat(injuries).filteredOn(f -> f.bodyArea() == BodyArea.LOWER_BACK).first()
                .satisfies(f -> assertThat(f.detail()).contains("L4-L5 disc protrusion"));
    }

    @Test
    void findsTheRestrictionAndAttachesItToTheBackNotToTheKnee() {
        List<ProposedFact> restrictions = of(FactCategory.RESTRICTION);

        assertThat(restrictions).hasSize(1);
        assertThat(restrictions.get(0).bodyArea()).isEqualTo(BodyArea.LOWER_BACK);
        assertThat(restrictions.get(0).detail()).contains("Avoid heavy spinal loading");
    }

    @Test
    void readsTheMeasurementsAndKeepsTheDoctorsWordingAsEvidence() {
        List<ProposedFact> measurements = of(FactCategory.MEASUREMENT);

        assertThat(measurements).extracting(ProposedFact::label).containsExactly(
                "Blood pressure", "Resting heart rate", "Total cholesterol", "LDL cholesterol", "Fasting glucose");
        assertThat(measurements.get(0).detail()).contains("128/84 mmHg", "slightly elevated").doesNotContain(" \u2014 ");
        assertThat(measurements.get(2).detail()).contains("214 mg/dL", "borderline high");
        assertThat(measurements.get(3).detail()).contains("138 mg/dL");
    }

    @Test
    void ldlIsNotAlsoReportedAsTheTotalCholesterol() {
        assertThat(of(FactCategory.MEASUREMENT)).filteredOn(f -> f.label().equals("Total cholesterol"))
                .singleElement().satisfies(f -> assertThat(f.detail()).contains("214").doesNotContain("138"));
    }

    @Test
    void negatedStatementsDoNotBecomeFacts() {
        assertThat(of(FactCategory.ALLERGY)).as("'No known food allergies'").isEmpty();
        // "no ligament tear confirmed": the tear is denied, but the knee PAIN before it is still reported once
        assertThat(of(FactCategory.INJURY)).filteredOn(f -> f.bodyArea() == BodyArea.KNEE).hasSize(1);
        assertThat(of(FactCategory.INJURY)).filteredOn(f -> f.bodyArea() == BodyArea.KNEE).first()
                .satisfies(f -> assertThat(f.detail()).contains("knee pain"));
    }

    @Test
    void ordinaryAdviceIsNotMistakenForAFinding() {
        // "Strengthen core and hip muscles", "Low-impact cardio is preferred", "Reduce saturated fat"
        assertThat(has(of(FactCategory.INJURY), BodyArea.HIP)).isFalse();
        assertThat(of(FactCategory.CONDITION)).isEmpty();
        assertThat(extractor.extract(SAMPLE)).hasSize(5 + 2 + 1); // 5 measurements + 2 injuries + 1 restriction
    }

    // ---------------------------------------------- other cases ----------------------------------------------

    @Test
    void understandsSpanishToo() {
        String text = """
                Lesión de rodilla izquierda (desgarro de menisco). Evitar saltos y correr.
                Presión arterial: 135/88 mmHg
                Alergia a la penicilina.
                Sin alergias a alimentos.
                """;

        List<ProposedFact> facts = extractor.extract(text);

        assertThat(facts).anyMatch(f -> f.category() == FactCategory.INJURY && f.bodyArea() == BodyArea.KNEE);
        assertThat(facts).anyMatch(f -> f.category() == FactCategory.RESTRICTION && f.label().equals("General restriction"));
        assertThat(facts).anyMatch(f -> f.label().equals("Blood pressure") && f.detail().contains("135/88"));
        assertThat(facts).filteredOn(f -> f.category() == FactCategory.ALLERGY).hasSize(1); // the penicillin one only
    }

    @Test
    void upperBackPainIsNotAlsoReportedAsLowerBack() {
        List<ProposedFact> facts = extractor.extract("Upper back pain after long hours at a desk.");

        assertThat(facts).extracting(ProposedFact::bodyArea).containsExactly(BodyArea.UPPER_BACK);
    }

    @Test
    void conditionsAreFoundUnlessDenied() {
        assertThat(extractor.extract("History of hypertension and asthma.")).extracting(ProposedFact::label)
                .containsExactlyInAnyOrder("Hypertension", "Asthma");
        assertThat(extractor.extract("No diabetes. Patient does not have asthma.")).isEmpty();
    }

    @Test
    void aRestrictionWithoutAnAreaOrAnEffortIsIgnored() {
        assertThat(extractor.extract("Limit alcohol. Avoid sugary drinks.")).isEmpty();
        assertThat(extractor.extract("Avoid heavy lifting.")).extracting(ProposedFact::bodyArea).containsExactly(BodyArea.GENERAL);
    }

    @Test
    void theSameFindingMentionedTwiceIsProposedOnce() {
        List<ProposedFact> facts = extractor.extract("Knee pain on stairs.\nKnee pain when running.");

        assertThat(facts).hasSize(1);
        assertThat(facts.get(0).detail()).isEqualTo("Knee pain on stairs."); // the first mention is kept
    }

    @Test
    void emptyAndUnrelatedTextGiveNothing() {
        assertThat(extractor.extract("")).isEmpty();
        assertThat(extractor.extract("   \n  ")).isEmpty();
        assertThat(extractor.extract(null)).isEmpty();
        assertThat(extractor.extract("Weather was nice. The report is attached.")).isEmpty();
    }

    @Test
    void aHugeDocumentCannotProduceAnUnboundedNumberOfFacts() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            text.append("Blood pressure: ").append(100 + i % 50).append("/80\n");
            text.append("Wrist pain ").append(i).append(".\n");
        }
        assertThat(extractor.extract(text.toString()).size()).isLessThanOrEqualTo(50);
    }

    @Test
    void detailNeverExceedsTheColumnLength() {
        String longSentence = "Knee pain " + "very ".repeat(100) + "severe.";

        assertThat(extractor.extract(longSentence).get(0).detail().length()).isLessThanOrEqualTo(255);
    }
}
