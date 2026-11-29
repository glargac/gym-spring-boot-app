package com.wellness.healthfact;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Used both to add a fact by hand and to edit an existing one. Status and source are never set by the client. */
public record FactRequest(
        @NotNull FactCategory category,
        BodyArea bodyArea,
        @NotBlank @Size(max = 120) String label,
        @Size(max = 255) String detail) {
}
