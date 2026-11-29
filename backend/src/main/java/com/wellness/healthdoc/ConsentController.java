package com.wellness.healthdoc;

import com.wellness.healthdoc.ConsentService.ConsentStatus;
import com.wellness.security.OwnerOnly;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users/{userId}/health-consent")
public class ConsentController {

    private final ConsentService service;

    public ConsentController(ConsentService service) {
        this.service = service;
    }

    @GetMapping
    @OwnerOnly
    public ConsentStatus status(@PathVariable Long userId) {
        return service.status(userId);
    }

    /** PUT = "the state is: granted". Idempotent, so pressing the button twice is harmless. */
    @PutMapping
    @OwnerOnly
    public ConsentStatus grant(@PathVariable Long userId) {
        return service.grant(userId);
    }

    /** Revoking stops further processing. Existing documents stay until the user deletes them (see the documents endpoint). */
    @DeleteMapping
    @OwnerOnly
    public ConsentStatus revoke(@PathVariable Long userId) {
        return service.revoke(userId);
    }
}
