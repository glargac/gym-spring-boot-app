package com.wellness.safety;

import com.wellness.healthfact.BodyArea;

/** One reason a rule objects to an exercise: the body area involved (for the plan and the explanation) and the words for the user. */
public record Objection(BodyArea area, String reason) {
}
