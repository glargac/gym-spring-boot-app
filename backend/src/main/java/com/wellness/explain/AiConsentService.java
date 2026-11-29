package com.wellness.explain;

import com.wellness.healthdoc.ConsentService.ConsentStatus;
import com.wellness.user.UserRepository;
import com.wellness.web.NotFoundException;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiConsentService {

    private final AiConsentRepository consents;
    private final UserRepository users;
    private final Clock clock;

    public AiConsentService(AiConsentRepository consents, UserRepository users, Clock clock) {
        this.consents = consents;
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ConsentStatus status(Long userId) {
        return consents.findById(userId)
                .map(c -> new ConsentStatus(c.isActive(), c.getGrantedAt(), c.getRevokedAt()))
                .orElse(new ConsentStatus(false, null, null));
    }

    @Transactional
    public ConsentStatus grant(Long userId) {
        LocalDateTime now = LocalDateTime.now(clock);
        AiConsent consent = consents.findById(userId).orElse(null);
        if (consent == null) {
            var user = users.findById(userId).orElseThrow(() -> new NotFoundException("User " + userId + " not found"));
            consent = new AiConsent(user, now);
        } else {
            consent.grant(now);
        }
        consents.save(consent);
        return new ConsentStatus(true, consent.getGrantedAt(), null);
    }

    @Transactional
    public ConsentStatus revoke(Long userId) {
        consents.findById(userId).ifPresent(c -> c.revoke(LocalDateTime.now(clock)));
        return status(userId);
    }

    @Transactional(readOnly = true)
    public void requireActive(Long userId) {
        if (!consents.findById(userId).map(AiConsent::isActive).orElse(false)) {
            throw new AiConsentRequiredException();
        }
    }
}
