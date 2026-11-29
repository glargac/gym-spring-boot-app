-- Separate permission for sending (a minimal part of) the user's plan to an AI provider.
-- Purpose limitation: agreeing to "process my health documents" (health_consent) does NOT cover this.
-- Shared migration (H2 + PostgreSQL).
CREATE TABLE ai_consent (
    user_id    BIGINT PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    granted_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP              -- NULL = consent is active
);
