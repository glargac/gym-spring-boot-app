package com.wellness.safety;

import com.wellness.healthfact.BodyArea;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.EnumSet;
import java.util.Set;

/**
 * What an exercise loads. KNOWN exercises have a profile (possibly with an empty set of areas); an exercise with
 * no profile at all is UNKNOWN, and the safety engine reports it instead of pretending it was checked.
 */
@Entity
@Table(name = "exercise_profile")
public class ExerciseProfile {

    @Id
    @Column(length = 120)
    private String name;

    // A set of enum values stored in its own table, without a separate entity class (@ElementCollection).
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "exercise_stress", joinColumns = @JoinColumn(name = "exercise_name"))
    @Column(name = "body_area", length = 20)
    @Enumerated(EnumType.STRING)
    private Set<BodyArea> stresses = EnumSet.noneOf(BodyArea.class);

    protected ExerciseProfile() {}

    /** Public so the safety rules can be unit-tested without a database. */
    public ExerciseProfile(String name, Set<BodyArea> stresses) {
        this.name = name;
        this.stresses = stresses.isEmpty() ? EnumSet.noneOf(BodyArea.class) : EnumSet.copyOf(stresses);
    }

    public String getName() { return name; }

    /** Read-only view: callers cannot change what an exercise loads by accident. */
    public Set<BodyArea> getStresses() { return java.util.Collections.unmodifiableSet(stresses); }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof ExerciseProfile p && name != null && name.equals(p.name));
    }

    @Override
    public int hashCode() { return getClass().hashCode(); }
}
