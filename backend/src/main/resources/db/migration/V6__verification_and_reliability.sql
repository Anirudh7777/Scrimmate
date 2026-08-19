-- ===========================================================================
-- V6 — account verification, Google sign-in, and the reliability score
-- ===========================================================================

-- ---------------------------------------------------------------------------
-- Email verification + OAuth
-- ---------------------------------------------------------------------------

ALTER TABLE users
    ADD COLUMN email_verified              BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN verification_token          VARCHAR(64),
    ADD COLUMN verification_expires_at     TIMESTAMPTZ,
    ADD COLUMN verification_sent_at        TIMESTAMPTZ,
    ADD COLUMN verification_resend_count   INT         NOT NULL DEFAULT 0,
    ADD COLUMN auth_provider               VARCHAR(20) NOT NULL DEFAULT 'PASSWORD',
    ADD COLUMN google_subject              VARCHAR(64);

-- A Google-only account has no password. Making this nullable is what allows
-- social sign-in to exist without inventing a fake password hash.
ALTER TABLE users ALTER COLUMN password_hash DROP NOT NULL;

-- One local account per Google identity. Uses the immutable Google 'sub'
-- claim rather than email, because a Google account's email can change while
-- 'sub' never does.
CREATE UNIQUE INDEX uq_users_google_subject ON users (google_subject)
    WHERE google_subject IS NOT NULL;

CREATE INDEX idx_users_verification_token ON users (verification_token)
    WHERE verification_token IS NOT NULL;

ALTER TABLE users ADD CONSTRAINT chk_users_auth_provider
    CHECK (auth_provider IN ('PASSWORD', 'GOOGLE'));

-- An account must be reachable by *some* credential.
ALTER TABLE users ADD CONSTRAINT chk_users_has_credential
    CHECK (password_hash IS NOT NULL OR google_subject IS NOT NULL);

-- ---------------------------------------------------------------------------
-- Reliability score
-- ---------------------------------------------------------------------------
--
-- Counters are denormalised onto users rather than aggregated from
-- event_participants on demand, because waitlist ordering reads the score on
-- every promotion and every waitlist render. Recomputing an aggregate there
-- would put a join over the whole participation history in the hot path.
--
-- ReliabilityService.recalculate() rebuilds these from the source rows, so a
-- drift bug is repairable rather than permanent.

ALTER TABLE users
    -- Stored 0-100. NOT a raw percentage — see ReliabilityService for the
    -- Bayesian smoothing that stops a 1-of-1 player outranking a 47-of-50 one.
    ADD COLUMN reliability_score      INT NOT NULL DEFAULT 80,
    ADD COLUMN games_attended         INT NOT NULL DEFAULT 0,
    ADD COLUMN games_no_show          INT NOT NULL DEFAULT 0,
    ADD COLUMN games_late_cancel      INT NOT NULL DEFAULT 0,
    ADD COLUMN games_early_cancel     INT NOT NULL DEFAULT 0,
    ADD COLUMN reliability_updated_at TIMESTAMPTZ;

ALTER TABLE users ADD CONSTRAINT chk_users_reliability_range
    CHECK (reliability_score BETWEEN 0 AND 100);

-- Waitlist ordering reads this constantly.
CREATE INDEX idx_users_reliability ON users (reliability_score DESC);

-- ---------------------------------------------------------------------------
-- Attendance
-- ---------------------------------------------------------------------------
--
-- PENDING      — game hasn't happened, or the host hasn't marked it yet
-- ATTENDED     — showed up
-- NO_SHOW      — committed and didn't appear. The only heavily penalised state.
-- LATE_CANCEL  — pulled out too close to kick-off to refill the slot
-- EARLY_CANCEL — pulled out with notice. Deliberately costs nothing.
-- EXCUSED      — host never marked it, or the game was cancelled. Never counts.

ALTER TABLE event_participants
    ADD COLUMN attendance           VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN attendance_marked_at TIMESTAMPTZ,
    ADD COLUMN attendance_marked_by BIGINT REFERENCES users (id);

ALTER TABLE event_participants ADD CONSTRAINT chk_participant_attendance
    CHECK (attendance IN ('PENDING','ATTENDED','NO_SHOW','LATE_CANCEL','EARLY_CANCEL','EXCUSED'));

CREATE INDEX idx_participants_attendance ON event_participants (event_id, attendance);

-- ---------------------------------------------------------------------------
-- Per-event waitlist policy
-- ---------------------------------------------------------------------------
--
-- Reliability-ordered waitlists are right for a competitive 11-a-side where a
-- no-show ruins the game. They are wrong for a beginners' session, where
-- ranking newcomers below regulars is exactly the opposite of the point. The
-- host chooses.

ALTER TABLE events
    ADD COLUMN priority_mode     VARCHAR(20) NOT NULL DEFAULT 'RELIABILITY',
    ADD COLUMN attendance_marked BOOLEAN     NOT NULL DEFAULT FALSE;

ALTER TABLE events ADD CONSTRAINT chk_events_priority_mode
    CHECK (priority_mode IN ('RELIABILITY', 'FIRST_COME'));

-- ---------------------------------------------------------------------------
-- Backfill
-- ---------------------------------------------------------------------------

-- Accounts that existed before verification did are grandfathered in. The
-- alternative — locking out every current user pending an email they never
-- expected — is worse than the marginal security gain.
UPDATE users SET email_verified = TRUE WHERE created_at < now();

-- Participants of already-finished games can never be fairly marked
-- retrospectively, so they are excused rather than counted.
UPDATE event_participants ep
SET attendance = 'EXCUSED'
FROM events e
WHERE e.id = ep.event_id
  AND e.ends_at < now()
  AND ep.attendance = 'PENDING';
