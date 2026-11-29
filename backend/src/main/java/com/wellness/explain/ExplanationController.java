package com.wellness.explain;

import com.wellness.security.OwnerOnly;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/{userId}/recommendation/explanation")
public class ExplanationController {

    private final ExplanationService service;

    public ExplanationController(ExplanationService service) {
        this.service = service;
    }

    /** POST, not GET: it can trigger a paid external call, so it is neither safe to repeat nor cacheable. */
    @PostMapping
    @OwnerOnly
    public ExplanationResponse explain(@PathVariable Long userId) {
        return service.explain(userId);
    }
}
