package com.wellness.explain;

import com.wellness.healthfact.BodyArea;
import com.wellness.plan.RecommendationResponse;
import com.wellness.plan.RecommendationResponse.RemovedExercise;
import java.util.List;

/**
 * DATA MINIMISATION made visible: this record is EVERYTHING the explanation feature knows about the user's plan, and
 * it is built from the already-safe recommendation. What it deliberately does NOT contain:
 *   name, email, user id, health documents or their text, measurements (BMI, blood pressure...), the labels or
 *   details of health facts, free text typed by the user, and the names of removed exercises (see removedNames).
 *
 * @param adjustedAreas display names of the body areas that caused removals ("Lower back"): the model hears WHERE the
 *                      plan was adjusted, never WHAT the injury is called or what the doctor wrote
 * @param removedNames  used ONLY by the validator to reject an answer that mentions a removed exercise. The prompt
 *                      builder never reads it, and a test proves those names never reach the prompt.
 */
public record ExplanationInput(
        String workoutName, int daysPerWeek, List<Day> days,
        int removedCount, List<String> adjustedAreas, List<String> removedNames,
        String mealPlanName, Integer targetKcal, List<Meal> meals) {

    public record Day(int index, String focus, List<Exercise> exercises) {}

    public record Exercise(String name, int sets, String reps) {}

    public record Meal(String type, String description, int kcal) {}

    public static ExplanationInput from(RecommendationResponse plan) {
        var workout = plan.workout();
        var meals = plan.mealPlan();

        List<Day> days = workout == null ? List.of() : workout.days().stream()
                .map(d -> new Day(d.dayIndex(), d.focus(), d.exercises().stream()
                        .map(e -> new Exercise(e.name(), e.sets(), e.reps())).toList()))
                .toList();
        List<RemovedExercise> removed = workout == null ? List.of() : workout.removed();
        List<String> areas = removed.stream().flatMap(r -> r.areas().stream()).distinct().map(BodyArea::displayName).toList();

        return new ExplanationInput(
                workout == null ? null : workout.name(), workout == null ? 0 : workout.daysPerWeek(), days,
                removed.size(), areas, removed.stream().map(RemovedExercise::name).distinct().toList(),
                meals == null ? null : meals.name(), plan.targetKcal(),
                meals == null ? List.of() : meals.meals().stream().map(m -> new Meal(m.type(), m.description(), m.kcal())).toList());
    }
}
