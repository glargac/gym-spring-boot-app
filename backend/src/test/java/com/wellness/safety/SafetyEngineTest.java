package com.wellness.safety;

import static org.assertj.core.api.Assertions.assertThat;

import com.wellness.healthfact.BodyArea;
import com.wellness.healthfact.FactCategory;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Plain unit tests: the engine and the rules are pure functions (no Spring, no database). */
class SafetyEngineTest {

    private final SafetyEngine engine = new SafetyEngine(List.of(new InjuryRule(), new RestrictionRule()));

    private static final ExerciseProfile SQUAT = new ExerciseProfile("Squat", Set.of(BodyArea.KNEE, BodyArea.HIP, BodyArea.LOWER_BACK));
    private static final ExerciseProfile BENCH = new ExerciseProfile("Bench press", Set.of(BodyArea.SHOULDER, BodyArea.ELBOW));
    private static final ExerciseProfile EASY_WALK = new ExerciseProfile("Cool-down walk", Set.of());

    private static SafetyFact injury(BodyArea area, String label) {
        return new SafetyFact(FactCategory.INJURY, area, label);
    }

    private static SafetyFact restriction(BodyArea area, String label) {
        return new SafetyFact(FactCategory.RESTRICTION, area, label);
    }

    @Test
    void anExerciseLoadingTheInjuredAreaIsRemovedWithTheReasonInPlainWords() {
        var verdict = engine.evaluate(SQUAT, List.of(injury(BodyArea.LOWER_BACK, "Lower back injury or pain")));

        assertThat(verdict.allowed()).isFalse();
        assertThat(verdict.checked()).isTrue();
        assertThat(verdict.reasons()).singleElement().asString()
                .contains("lower back").contains("Lower back injury or pain");
    }

    @Test
    void anExerciseThatLoadsAnotherAreaStays() {
        var verdict = engine.evaluate(BENCH, List.of(injury(BodyArea.LOWER_BACK, "Lower back injury or pain")));

        assertThat(verdict.allowed()).isTrue();
        assertThat(verdict.reasons()).isEmpty();
    }

    @Test
    void aRestrictionRemovesExercisesToo() {
        var verdict = engine.evaluate(SQUAT, List.of(restriction(BodyArea.KNEE, "Avoid deep knee bending")));

        assertThat(verdict.allowed()).isFalse();
        assertThat(verdict.reasons()).singleElement().asString().contains("restriction").contains("knee");
    }

    @Test
    void severalFactsGiveSeveralReasons() {
        var verdict = engine.evaluate(SQUAT, List.of(injury(BodyArea.KNEE, "Knee pain"), restriction(BodyArea.LOWER_BACK, "No spinal loading")));

        assertThat(verdict.allowed()).isFalse();
        assertThat(verdict.reasons()).hasSize(2);
    }

    @Test
    void noFactsMeansNothingIsRemoved() {
        assertThat(engine.evaluate(SQUAT, List.of()).allowed()).isTrue();
    }

    @Test
    void measurementsAndConditionsDoNotRemoveExercisesYet() {
        // There is no rule for them (yet); the engine must not invent one.
        var facts = List.of(new SafetyFact(FactCategory.MEASUREMENT, null, "Blood pressure"),
                new SafetyFact(FactCategory.CONDITION, null, "Hypertension"),
                new SafetyFact(FactCategory.ALLERGY, null, "Allergy"));

        assertThat(engine.evaluate(SQUAT, facts).allowed()).isTrue();
        assertThat(engine.unenforceable(facts)).isEmpty();
    }

    @Test
    void anExerciseKnownToLoadNothingIsCheckedAndAllowed() {
        var verdict = engine.evaluate(EASY_WALK, List.of(injury(BodyArea.KNEE, "Knee pain")));

        assertThat(verdict.allowed()).isTrue();
        assertThat(verdict.checked()).isTrue(); // "known, loads nothing", which is different from "unknown"
    }

    @Test
    void anUnknownExerciseIsKeptButReportedAsNotChecked() {
        var verdict = engine.evaluate(null, List.of(injury(BodyArea.KNEE, "Knee pain")));

        assertThat(verdict.allowed()).isTrue();
        assertThat(verdict.checked()).isFalse();
    }

    @Test
    void aFactWithoutASpecificAreaCannotBeEnforcedAndIsReportedNotIgnored() {
        var general = injury(BodyArea.GENERAL, "General restriction");
        var noArea = restriction(null, "Avoid heavy lifting");

        assertThat(engine.evaluate(SQUAT, List.of(general, noArea)).allowed()).isTrue(); // nothing to match against
        assertThat(engine.unenforceable(List.of(general, noArea))).hasSize(2)
                .allSatisfy(note -> assertThat(note).contains("could not be applied").contains("professional"));
        assertThat(engine.hasEnforceableFacts(List.of(general, noArea))).isFalse();
    }

    @Test
    void enforceableFactsAreDetected() {
        assertThat(engine.hasEnforceableFacts(List.of(injury(BodyArea.KNEE, "Knee pain")))).isTrue();
        assertThat(engine.hasEnforceableFacts(List.of())).isFalse();
    }

    @Test
    void theProfileExposesAReadOnlyViewOfWhatItLoads() {
        org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
                () -> SQUAT.getStresses().add(BodyArea.NECK));
    }
}
