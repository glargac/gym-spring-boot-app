package com.wellness.healthfact;

/**
 * The part of the body a fact is about. The rules engine (next step) will tag every exercise with the areas it
 * stresses and remove it when a CONFIRMED injury or restriction touches the same area, so this list is the shared vocabulary.
 * Adding a value needs a new migration too: the CHECK constraint in V6 repeats this list (a deliberate trade-off,
 * the database then refuses any value the code does not know).
 */
public enum BodyArea {
    NECK("Neck"),
    SHOULDER("Shoulder"),
    UPPER_BACK("Upper back"),
    LOWER_BACK("Lower back"),
    ELBOW("Elbow"),
    WRIST("Wrist"),
    HIP("Hip"),
    KNEE("Knee"),
    ANKLE("Ankle"),
    /** "Not one specific place": whole-body or unknown. */
    GENERAL("General");

    private final String displayName;

    BodyArea(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
