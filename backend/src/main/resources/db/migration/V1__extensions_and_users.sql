-- ---------------------------------------------------------------------------
-- V1: Extensions, users, and the versioned liability waiver
-- ---------------------------------------------------------------------------

-- PostGIS  -> "grounds near me" radius search (V3)
-- pg_trgm  -> fuzzy sport-name duplicate detection (V2)
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ---------------------------------------------------------------------------
-- Waiver: versioned so we can re-prompt users when the text changes.
-- ---------------------------------------------------------------------------
CREATE TABLE waiver_versions (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    version         INTEGER      NOT NULL UNIQUE,
    body_markdown   TEXT         NOT NULL,
    effective_from  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    is_current      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Only one row may be the current waiver at a time.
CREATE UNIQUE INDEX idx_waiver_only_one_current
    ON waiver_versions (is_current)
    WHERE is_current = TRUE;

-- ---------------------------------------------------------------------------
-- Users
-- ---------------------------------------------------------------------------
CREATE TABLE users (
    id                       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email                    VARCHAR(255) NOT NULL,
    password_hash            VARCHAR(255) NOT NULL,
    display_name             VARCHAR(100) NOT NULL,
    phone                    VARCHAR(32),
    avatar_url               TEXT,
    role                     VARCHAR(20)  NOT NULL DEFAULT 'USER',

    -- Coarse home area only. We deliberately do NOT store a location history:
    -- the feed asks for browser geolocation per session and never persists it.
    home_city                VARCHAR(120),
    home_region              VARCHAR(120),
    home_country             VARCHAR(120),

    -- Waiver acceptance record
    waiver_version_accepted  INTEGER,
    waiver_accepted_at       TIMESTAMPTZ,
    waiver_accepted_ip       VARCHAR(64),

    is_active                BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT chk_users_role CHECK (role IN ('USER', 'ADMIN'))
);

-- Case-insensitive uniqueness: Foo@x.com and foo@x.com are the same account.
CREATE UNIQUE INDEX idx_users_email_lower ON users (LOWER(email));
CREATE INDEX idx_users_role ON users (role);

-- ---------------------------------------------------------------------------
-- Refresh tokens (rotating; a used token is revoked, reuse is detectable)
-- ---------------------------------------------------------------------------
CREATE TABLE refresh_tokens (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash    VARCHAR(255) NOT NULL UNIQUE,
    expires_at    TIMESTAMPTZ  NOT NULL,
    revoked_at    TIMESTAMPTZ,
    replaced_by   VARCHAR(255),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_refresh_tokens_user ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_expires ON refresh_tokens (expires_at);

-- ---------------------------------------------------------------------------
-- Admin audit log — every moderation action is recorded.
-- ---------------------------------------------------------------------------
CREATE TABLE admin_audit_log (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_user_id  BIGINT       NOT NULL REFERENCES users (id),
    action         VARCHAR(60)  NOT NULL,
    entity_type    VARCHAR(40)  NOT NULL,
    entity_id      BIGINT       NOT NULL,
    reason         TEXT,
    metadata       JSONB,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_entity ON admin_audit_log (entity_type, entity_id);
CREATE INDEX idx_audit_admin ON admin_audit_log (admin_user_id, created_at DESC);
