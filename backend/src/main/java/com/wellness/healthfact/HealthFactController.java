package com.wellness.healthfact;

import com.wellness.security.OwnerOnly;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Owner-only, like the documents they come from: not even an ADMIN may read someone's health facts. */
@RestController
@RequestMapping("/api/users/{userId}/health-facts")
public class HealthFactController {

    private final HealthFactService service;

    public HealthFactController(HealthFactService service) {
        this.service = service;
    }

    @GetMapping
    @OwnerOnly
    public List<FactView> list(@PathVariable Long userId) {
        return service.list(userId);
    }

    /** A fact the user types in themselves: it starts CONFIRMED. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @OwnerOnly
    public FactView add(@PathVariable Long userId, @Valid @RequestBody FactRequest request) {
        return service.add(userId, request);
    }

    @PutMapping("/{factId}")
    @OwnerOnly
    public FactView edit(@PathVariable Long userId, @PathVariable Long factId, @Valid @RequestBody FactRequest request) {
        return service.edit(userId, factId, request);
    }

    /** Actions are POSTs on a sub-resource, not a generic PATCH of "status": only the allowed transitions exist. */
    @PostMapping("/{factId}/confirm")
    @OwnerOnly
    public FactView confirm(@PathVariable Long userId, @PathVariable Long factId) {
        return service.confirm(userId, factId);
    }

    @PostMapping("/{factId}/reject")
    @OwnerOnly
    public FactView reject(@PathVariable Long userId, @PathVariable Long factId) {
        return service.reject(userId, factId);
    }

    @PostMapping("/confirm-all")
    @OwnerOnly
    public List<FactView> confirmAll(@PathVariable Long userId, @RequestParam Long documentId) {
        return service.confirmAllFrom(userId, documentId);
    }

    /** Re-runs fact extraction on one stored document; decisions the user already made are kept. */
    @PostMapping("/refresh")
    @OwnerOnly
    public List<FactView> refresh(@PathVariable Long userId, @RequestParam Long documentId) {
        return service.refresh(userId, documentId);
    }

    @DeleteMapping("/{factId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @OwnerOnly
    public void delete(@PathVariable Long userId, @PathVariable Long factId) {
        service.delete(userId, factId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @OwnerOnly
    public void deleteAll(@PathVariable Long userId) {
        service.deleteAll(userId);
    }
}
