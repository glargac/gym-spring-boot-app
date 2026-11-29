package com.wellness.safety;

import static com.wellness.support.Registrations.aRegistration;
import static org.assertj.core.api.Assertions.assertThat;

import com.wellness.healthdoc.ConsentService;
import com.wellness.healthfact.BodyArea;
import com.wellness.healthfact.FactCategory;
import com.wellness.healthfact.FactRequest;
import com.wellness.healthfact.FactView;
import com.wellness.healthfact.HealthFact;
import com.wellness.healthfact.HealthFactRepository;
import com.wellness.healthfact.HealthFactService;
import com.wellness.healthfact.ProposedFact;
import com.wellness.plan.RecommendationResponse;
import com.wellness.plan.RecommendationService;
import com.wellness.user.PreferenceService;
import com.wellness.user.PreferencesRequest;
import com.wellness.user.UserRepository;
import com.wellness.user.UserService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The safety rules inside the real recommendation, on the seeded "Lose weight / Gym / 3 days" template:
 *   day 1: Squat, Romanian deadlift, Incline treadmill
 *   day 2: Bench press, Barbell row, Plank
 *   day 3: Overhead press, Curls and dips, HIIT bike
 */
@SpringBootTest
@Transactional
class RecommendationSafetyTest {

    @Autowired UserService users;
    @Autowired UserRepository userRepository;
    @Autowired PreferenceService preferences;
    @Autowired ConsentService consent;
    @Autowired HealthFactService facts;
    @Autowired HealthFactRepository factRepository;
    @Autowired RecommendationService recommendations;
    @Autowired JdbcTemplate jdbc;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = users.register(aRegistration().email("safety@example.com").build()).getId();
        preferences.save(userId, new PreferencesRequest("LOSE_WEIGHT", "GYM", "STANDARD", 3, new BigDecimal("1.5"), null));
        consent.grant(userId);
    }

    private FactView confirmedFact(FactCategory category, BodyArea area, String label) {
        return facts.add(userId, new FactRequest(category, area, label, null)); // typed by hand = starts CONFIRMED
    }

    private List<String> exercisesOfDay(RecommendationResponse r, int dayIndex) {
        return r.workout().days().stream().filter(d -> d.dayIndex() == dayIndex).findFirst().orElseThrow()
                .exercises().stream().map(e -> e.name()).toList();
    }

    @Test
    void withoutConfirmedFactsTheWorkoutIsUntouched() {
        var r = recommendations.recommend(userId);

        assertThat(r.workout().removed()).isEmpty();
        assertThat(exercisesOfDay(r, 1)).containsExactly("Squat", "Romanian deadlift", "Incline treadmill");
        assertThat(r.notes()).isEmpty();
    }

    @Test
    void aConfirmedLowerBackInjuryRemovesTheExercisesThatLoadTheBackAndExplainsWhy() {
        confirmedFact(FactCategory.INJURY, BodyArea.LOWER_BACK, "Lower back injury or pain");

        var r = recommendations.recommend(userId);

        assertThat(r.workout().removed()).extracting(x -> x.name())
                .containsExactlyInAnyOrder("Squat", "Romanian deadlift", "Barbell row", "Overhead press");
        assertThat(r.workout().removed()).allSatisfy(x -> assertThat(x.reasons()).singleElement().asString().contains("lower back"));
        assertThat(exercisesOfDay(r, 1)).containsExactly("Incline treadmill");
        assertThat(exercisesOfDay(r, 2)).containsExactly("Bench press", "Plank"); // plank is tagged shoulder+wrist: it stays
        assertThat(exercisesOfDay(r, 3)).containsExactly("Curls and dips", "HIIT bike");
        assertThat(r.notes()).anyMatch(n -> n.contains("4 exercises were removed"));
    }

    @Test
    void aConfirmedRestrictionDoesTheSame() {
        confirmedFact(FactCategory.RESTRICTION, BodyArea.LOWER_BACK, "Lower back restriction");

        var r = recommendations.recommend(userId);

        assertThat(r.workout().removed()).extracting(x -> x.name()).contains("Squat", "Romanian deadlift");
        assertThat(r.workout().removed().get(0).reasons().get(0)).contains("restriction");
    }

    @Test
    void proposedAndRejectedFactsNeverChangeThePlan() {
        // a machine's PROPOSAL, not yet accepted by anyone
        var user = userRepository.findById(userId).orElseThrow();
        factRepository.save(HealthFact.proposed(user, null,
                new ProposedFact(FactCategory.INJURY, BodyArea.LOWER_BACK, "Lower back injury or pain", "found in a document"),
                LocalDateTime.now()));
        // a fact the user confirmed and then rejected
        FactView toReject = confirmedFact(FactCategory.INJURY, BodyArea.KNEE, "Knee injury or pain");
        facts.reject(userId, toReject.id());

        var r = recommendations.recommend(userId);

        assertThat(r.workout().removed()).isEmpty();
        assertThat(exercisesOfDay(r, 1)).containsExactly("Squat", "Romanian deadlift", "Incline treadmill");
    }

    @Test
    void withdrawingAConfirmationBringsTheExercisesBack() {
        FactView fact = confirmedFact(FactCategory.INJURY, BodyArea.LOWER_BACK, "Lower back injury or pain");
        assertThat(recommendations.recommend(userId).workout().removed()).isNotEmpty();

        facts.reject(userId, fact.id());

        assertThat(recommendations.recommend(userId).workout().removed()).isEmpty();
    }

    @Test
    void aDayWhereEverythingIsRemovedIsReportedNotHiddenAndNotDropped() {
        confirmedFact(FactCategory.INJURY, BodyArea.SHOULDER, "Shoulder injury or pain");
        confirmedFact(FactCategory.INJURY, BodyArea.KNEE, "Knee injury or pain");

        var r = recommendations.recommend(userId);

        assertThat(exercisesOfDay(r, 3)).isEmpty(); // overhead press, curls and dips (shoulder), HIIT bike (knee)
        assertThat(r.workout().days()).hasSize(3); // the day is still there
        assertThat(r.notes()).anyMatch(n -> n.contains("Every exercise on day 3") && n.contains("professional"));
    }

    @Test
    void aFactWithoutASpecificAreaIsReportedAsNotApplied() {
        confirmedFact(FactCategory.RESTRICTION, BodyArea.GENERAL, "General restriction");

        var r = recommendations.recommend(userId);

        assertThat(r.workout().removed()).isEmpty();
        assertThat(r.notes()).anyMatch(n -> n.contains("General restriction") && n.contains("could not be applied"));
    }

    @Test
    void anExerciseWithoutAProfileIsKeptButReportedAsNotChecked() {
        jdbc.update("insert into workout_exercise (day_id, name, sets, reps) values ("
                + "(select d.id from workout_day d join workout_template t on t.id = d.template_id "
                + "where t.name = 'Full body + cardio (3 days)' and d.day_index = 1), 'Mystery move', 3, '10')");
        confirmedFact(FactCategory.INJURY, BodyArea.LOWER_BACK, "Lower back injury or pain");

        var r = recommendations.recommend(userId);

        assertThat(exercisesOfDay(r, 1)).contains("Mystery move"); // not removed: nothing is known about it
        assertThat(r.notes()).anyMatch(n -> n.contains("Mystery move") && n.contains("could not be checked"));
    }

    @Test
    void everyExerciseInTheSeedDataHasAProfile() {
        // Guard for the data: a new seeded exercise without a profile would silently skip the safety check.
        List<String> unprofiled = jdbc.queryForList("select distinct e.name from workout_exercise e "
                + "where lower(e.name) not in (select lower(p.name) from exercise_profile p)", String.class);

        assertThat(unprofiled).isEmpty();
    }
}
