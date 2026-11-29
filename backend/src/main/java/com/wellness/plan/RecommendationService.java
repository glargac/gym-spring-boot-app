package com.wellness.plan;

import com.wellness.health.HealthMetrics;
import com.wellness.health.HealthMetricsService;
import com.wellness.meal.MealPlan;
import com.wellness.meal.MealPlanRepository;
import com.wellness.plan.RecommendationResponse.DayView;
import com.wellness.plan.RecommendationResponse.ExerciseView;
import com.wellness.plan.RecommendationResponse.MealPlanView;
import com.wellness.plan.RecommendationResponse.MealView;
import com.wellness.plan.RecommendationResponse.RemovedExercise;
import com.wellness.plan.RecommendationResponse.WorkoutView;
import com.wellness.healthfact.HealthFactService;
import com.wellness.safety.ExerciseProfile;
import com.wellness.safety.ExerciseProfileRepository;
import com.wellness.safety.SafetyEngine;
import com.wellness.safety.SafetyFact;
import com.wellness.user.AppUser;
import com.wellness.user.UserPreference;
import com.wellness.user.UserPreferenceRepository;
import com.wellness.user.UserRepository;
import com.wellness.web.NotFoundException;
import com.wellness.workout.WorkoutTemplate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecommendationService {

    /** Common safety floor for an unsupervised plan; a large deficit on a small person would otherwise go below it. */
    static final int MIN_DAILY_KCAL = 1200;

    private final UserRepository users;
    private final UserPreferenceRepository preferences;
    private final HealthMetricsService health;
    private final List<WorkoutMatchStrategy> workoutStrategies; // injected already sorted by @Order
    private final MealPlanRepository mealPlans;
    private final HealthFactService healthFacts;
    private final ExerciseProfileRepository exerciseProfiles;
    private final SafetyEngine safety;

    public RecommendationService(UserRepository users, UserPreferenceRepository preferences,
                                 HealthMetricsService health, List<WorkoutMatchStrategy> workoutStrategies,
                                 MealPlanRepository mealPlans, HealthFactService healthFacts,
                                 ExerciseProfileRepository exerciseProfiles, SafetyEngine safety) {
        this.users = users;
        this.preferences = preferences;
        this.health = health;
        this.workoutStrategies = workoutStrategies;
        this.mealPlans = mealPlans;
        this.healthFacts = healthFacts;
        this.exerciseProfiles = exerciseProfiles;
        this.safety = safety;
    }

    /** One transaction: the lazy days/exercises/meals are read while mapping to views (open-in-view is off). */
    @Transactional(readOnly = true)
    public RecommendationResponse recommend(Long userId) {
        AppUser user = users.findById(userId).orElseThrow(() -> new NotFoundException("User " + userId + " not found"));
        UserPreference pref = preferences.findById(userId).orElseThrow(() ->
                new NotFoundException("User " + userId + " has no preferences yet: PUT /api/users/" + userId + "/preferences first"));

        HealthMetrics metrics = health.calculate(user.getSex(), user.getBirthDate(), user.getHeightCm(),
                user.getWeightKg().doubleValue(), user.getActivityLevel());

        List<String> notes = new ArrayList<>();
        WorkoutView workout = applySafety(pickWorkout(pref, notes), userId, notes);
        MealPlan mealPlan = pickMealPlan(pref, notes);

        Integer targetKcal = null;
        MealPlanView mealView = null;
        if (mealPlan != null) {
            long raw = Math.round(metrics.tdee() + mealPlan.getKcalAdjust());
            targetKcal = (int) Math.max(raw, MIN_DAILY_KCAL);
            if (raw < MIN_DAILY_KCAL) {
                notes.add("Your calculated target (" + raw + " kcal) is below the safe minimum, so it was raised to "
                        + MIN_DAILY_KCAL + " kcal. Talk to a professional before eating less than that.");
            }
            mealView = toView(mealPlan, targetKcal);
        }
        if (mealView != null) {
            notes.addAll(excludedFoodWarnings(pref.getExcludedFoods(), mealView));
        }
        return new RecommendationResponse(metrics, targetKcal, workout, mealView, notes);
    }

    private WorkoutView pickWorkout(UserPreference pref, List<String> notes) {
        for (WorkoutMatchStrategy strategy : workoutStrategies) {
            var found = strategy.find(pref);
            if (found.isPresent()) {
                return toView(found.get(), strategy.describe());
            }
        }
        notes.add("No workout plan exists yet for goal " + pref.getGoal().getCode());
        return null;
    }

    /**
     * The safety step: removes exercises that clash with the user's CONFIRMED health facts. It runs on the plan that was
     * matched by goal, location and days, so the plan is chosen first and then made safe. PROPOSED and REJECTED facts
     * are never consulted: only what the user confirmed counts.
     *
     * Everything that could not be enforced is said out loud in the notes (facts without a body area, exercises
     * without a profile, days that ended up empty). Silence would look like "checked and fine".
     */
    private WorkoutView applySafety(WorkoutView workout, Long userId, List<String> notes) {
        if (workout == null) {
            return null;
        }
        List<SafetyFact> confirmed = healthFacts.confirmed(userId).stream()
                .map(f -> new SafetyFact(f.getCategory(), f.getBodyArea(), f.getLabel()))
                .toList();
        if (confirmed.isEmpty()) {
            return workout; // nothing the user has confirmed, so nothing to enforce
        }
        notes.addAll(safety.unenforceable(confirmed));

        Map<String, ExerciseProfile> profiles = exerciseProfiles.findAll().stream()
                .collect(Collectors.toMap(p -> profileKey(p.getName()), Function.identity()));

        List<DayView> days = new ArrayList<>();
        List<RemovedExercise> removed = new ArrayList<>();
        Set<String> unchecked = new LinkedHashSet<>();
        for (DayView day : workout.days()) {
            List<ExerciseView> kept = new ArrayList<>();
            for (ExerciseView exercise : day.exercises()) {
                var verdict = safety.evaluate(profiles.get(profileKey(exercise.name())), confirmed);
                if (verdict.allowed()) {
                    kept.add(exercise);
                } else {
                    removed.add(new RemovedExercise(day.dayIndex(), exercise.name(), verdict.reasons(), verdict.areas()));
                }
                if (!verdict.checked()) {
                    unchecked.add(exercise.name());
                }
            }
            if (kept.isEmpty() && !day.exercises().isEmpty()) {
                notes.add("Every exercise on day " + day.dayIndex() + " (" + day.focus() + ") was removed for your safety. "
                        + "Ask a professional for a suitable alternative.");
            }
            days.add(new DayView(day.dayIndex(), day.focus(), kept));
        }
        if (!removed.isEmpty()) {
            notes.add(removed.size() + " exercise" + (removed.size() == 1 ? " was" : "s were")
                    + " removed from this plan because of your confirmed health facts (details below).");
        }
        if (!unchecked.isEmpty() && safety.hasEnforceableFacts(confirmed)) {
            notes.add("These exercises have no body-area information yet, so they could not be checked against your health facts: "
                    + String.join(", ", unchecked) + ".");
        }
        return new WorkoutView(workout.name(), workout.matchedBy(), workout.daysPerWeek(), days, removed);
    }

    private static String profileKey(String exerciseName) {
        return exerciseName.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * Diet is a HARD constraint (ethics, allergies, health): unlike location, we never fall back to another diet,
     * because handing a vegan a chicken plan is worse than handing them nothing.
     */
    private MealPlan pickMealPlan(UserPreference pref, List<String> notes) {
        var found = mealPlans.findByGoalCodeAndDietTypeCodeOrderById(pref.getGoal().getCode(), pref.getDietType().getCode());
        if (found.isEmpty()) {
            notes.add("No meal plan exists yet for goal " + pref.getGoal().getCode()
                    + " with diet " + pref.getDietType().getCode());
            return null;
        }
        return found.get(0);
    }

    /** Naive substring match on the meal description: it can miss synonyms and plurals, so it is a warning, not a guarantee. */
    private List<String> excludedFoodWarnings(String excludedFoods, MealPlanView plan) {
        if (excludedFoods == null || excludedFoods.isBlank()) {
            return List.of();
        }
        List<String> warnings = new ArrayList<>();
        Arrays.stream(excludedFoods.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .forEach(food -> plan.meals().stream()
                        .filter(m -> m.description().toLowerCase(Locale.ROOT).contains(food))
                        .forEach(m -> warnings.add("Meal '" + m.description() + "' may contain '" + food + "', which you excluded")));
        return warnings;
    }

    private WorkoutView toView(WorkoutTemplate t, String matchedBy) {
        List<DayView> days = t.getDays().stream()
                .map(d -> new DayView(d.getDayIndex(), d.getFocus(), d.getExercises().stream()
                        .map(e -> new ExerciseView(e.getName(), e.getSets(), e.getReps())).toList()))
                .toList();
        return new WorkoutView(t.getName(), matchedBy, t.getDaysPerWeek(), days, List.of());
    }

    /**
     * The stored kcal are proportions of a base day. Scaling every meal by target / baseTotal makes the plan add up
     * to the user's own target instead of a fixed number that contradicts it.
     */
    private MealPlanView toView(MealPlan p, int targetKcal) {
        int baseTotal = p.getMeals().stream().mapToInt(m -> m.getKcal()).sum();
        double factor = baseTotal == 0 ? 1.0 : (double) targetKcal / baseTotal;
        List<MealView> meals = p.getMeals().stream()
                .map(m -> new MealView(m.getMealType().name(), m.getDescription(), (int) Math.round(m.getKcal() * factor)))
                .toList();
        int total = meals.stream().mapToInt(MealView::kcal).sum(); // may differ from the target by a few kcal of rounding
        return new MealPlanView(p.getName(), p.getKcalAdjust(), total, Math.round(factor * 100) / 100.0, meals);
    }
}
