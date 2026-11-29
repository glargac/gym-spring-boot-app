package com.wellness.safety;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExerciseProfileRepository extends JpaRepository<ExerciseProfile, String> {

    /** One query for all profiles AND their stress sets (the table is small): no N+1 while the plan is checked. */
    @Override
    @EntityGraph(attributePaths = "stresses")
    List<ExerciseProfile> findAll();
}
