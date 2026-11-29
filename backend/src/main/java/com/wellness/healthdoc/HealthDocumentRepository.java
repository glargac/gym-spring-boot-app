package com.wellness.healthdoc;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HealthDocumentRepository extends JpaRepository<HealthDocument, Long> {

    List<HealthDocument> findByUserIdOrderByIdDesc(Long userId);

    /** Always look documents up WITH the owner: asking for someone else's id then looks exactly like "not found". */
    Optional<HealthDocument> findByIdAndUserId(Long id, Long userId);

    long countByUserId(Long userId);

    void deleteByUserId(Long userId);
}
