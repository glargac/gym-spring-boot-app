package com.wellness.healthfact;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HealthFactRepository extends JpaRepository<HealthFact, Long> {

    List<HealthFact> findByUserIdOrderByIdDesc(Long userId);

    List<HealthFact> findByUserIdAndStatusOrderById(Long userId, FactStatus status);

    List<HealthFact> findByUserIdAndDocumentIdAndStatus(Long userId, Long documentId, FactStatus status);

    List<HealthFact> findByDocumentId(Long documentId);

    /** Always with the owner: someone else's id then looks exactly like "not found". */
    Optional<HealthFact> findByIdAndUserId(Long id, Long userId);

    long countByUserId(Long userId);

    void deleteByUserId(Long userId);
}
