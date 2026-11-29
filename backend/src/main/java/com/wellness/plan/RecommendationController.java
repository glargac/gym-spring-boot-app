package com.wellness.plan;

import com.wellness.security.OwnerOnly;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Owner-only: the plan now carries health-derived details ("removed because of your injury"), so not even an ADMIN may read it. */
@RestController
@RequestMapping("/api/users/{userId}/recommendation")
public class RecommendationController {

    private final RecommendationService service;

    public RecommendationController(RecommendationService service) {
        this.service = service;
    }

    @GetMapping
    @OwnerOnly
    public RecommendationResponse get(@PathVariable Long userId) {
        return service.recommend(userId);
    }
}
