package com.wellness.plan;

import com.wellness.health.HealthMetrics;
import com.wellness.healthfact.BodyArea;
import java.util.List;

/** workout and mealPlan are null when nothing suitable exists; "notes" says why. */
public record RecommendationResponse(
        HealthMetrics metrics,
        Integer targetKcal,
        WorkoutView workout,
        MealPlanView mealPlan,
        List<String> notes) {

    /** removed: exercises taken out of the template because of the user's CONFIRMED health facts, each with the reason. */
    public record WorkoutView(String name, String matchedBy, int daysPerWeek, List<DayView> days, List<RemovedExercise> removed) {}

    /** areas: the body areas that caused the removal (the explanation uses these, never the exercise name or the fact text). */
    public record RemovedExercise(int dayIndex, String name, List<String> reasons, List<BodyArea> areas) {}

    public record DayView(int dayIndex, String focus, List<ExerciseView> exercises) {}

    public record ExerciseView(String name, int sets, String reps) {}

    /** kcal in meals are already scaled to the user's target; portionFactor says by how much the stored plan was scaled. */
    public record MealPlanView(String name, int kcalAdjust, int totalKcal, double portionFactor, List<MealView> meals) {}

    public record MealView(String type, String description, int kcal) {}
}
