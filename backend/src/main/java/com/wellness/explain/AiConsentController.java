package com.wellness.explain;

import com.wellness.healthdoc.ConsentService.ConsentStatus;
import com.wellness.security.OwnerOnly;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/{userId}/ai-consent")
public class AiConsentController {

    private final AiConsentService service;

    public AiConsentController(AiConsentService service) {
        this.service = service;
    }

    @GetMapping
    @OwnerOnly
    public ConsentStatus status(@PathVariable Long userId) {
        return service.status(userId);
    }

    @PutMapping
    @OwnerOnly
    public ConsentStatus grant(@PathVariable Long userId) {
        return service.grant(userId);
    }

    /** Withdrawing takes effect immediately: the next explanation request is refused. Nothing was stored on our side. */
    @DeleteMapping
    @OwnerOnly
    public ConsentStatus revoke(@PathVariable Long userId) {
        return service.revoke(userId);
    }
}
