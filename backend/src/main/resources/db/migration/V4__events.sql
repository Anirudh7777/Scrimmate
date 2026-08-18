-- ---------------------------------------------------------------------------
-- V4: Events and participants.
--
-- The interesting constraint here is capacity. Two people tapping "Join" on
-- the last slot of a 10-person game at the same instant must not both get in.
-- Defence in depth:
--   1. app layer   -> SELECT ... FOR UPDATE on the event row (pessimistic)
--   2. @Version    -> optimistic lock column as a backstop
--   3. DB layer    -> UNIQUE (event_id, user_id) makes double-join impossible
--                     even if the application logic is wrong
-- ---------------------------------------------------------------------------

CREATE TABLE events (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title             VARCHAR(160) NOT NULL,

    sport_id          BIGINT       NOT NULL REFERENCES sports (id),
    sport_format_id   BIGINT       REFERENCES sport_formats (id) ON DELETE SET NULL,
    ground_id         BIGINT       NOT NULL REFERENCES grounds (id),
    host_user_id      BIGINT       NOT NULL REFERENCES users (id),

    starts_at         TIMESTAMPTZ  NOT NULL,
    ends_at           TIMESTAMPTZ  NOT NULL,

    capacity          INTEGER      NOT NULL,
    min_players       INTEGER      NOT NULL DEFAULT 2,

    skill_level       VARCHAR(20)  NOT NULL DEFAULT 'ALL_WELCOME',
    cost_per_head     NUMERIC(10, 2) NOT NULL DEFAULT 0,
    currency          VARCHAR(3)   NOT NULL DEFAULT 'USD',
    notes             TEXT,

    status            VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    cancelled_reason  TEXT,

    -- Optimistic-lock backstop behind the pessimistic lock in the join path.
    version           BIGINT       NOT NULL DEFAULT 0,

    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT chk_events_status CHECK (status IN ('OPEN', 'FULL', 'CANCELLED', 'COMPLETED')),
    CONSTRAINT chk_events_skill  CHECK (skill_level IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED', 'ALL_WELCOME')),
    CONSTRAINT chk_events_capacity CHECK (capacity >= 2),
    CONSTRAINT chk_events_min_players CHECK (min_players >= 2 AND min_players <= capacity),
    CONSTRAINT chk_events_time_order CHECK (ends_at > starts_at),
    CONSTRAINT chk_events_cost CHECK (cost_per_head >= 0)
);

CREATE INDEX idx_events_starts_at ON events (starts_at);
CREATE INDEX idx_events_ground ON events (ground_id);
CREATE INDEX idx_events_sport ON events (sport_id);
CREATE INDEX idx_events_host ON events (host_user_id);
CREATE INDEX idx_events_status ON events (status);
-- Covering index for the main feed predicate: open, future, by sport.
CREATE INDEX idx_events_feed ON events (status, starts_at, sport_id);

-- ---------------------------------------------------------------------------
-- Participants, including the waitlist.
-- ---------------------------------------------------------------------------
CREATE TABLE event_participants (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id    BIGINT       NOT NULL REFERENCES events (id) ON DELETE CASCADE,
    user_id     BIGINT       NOT NULL REFERENCES users (id)  ON DELETE CASCADE,
    status      VARCHAR(20)  NOT NULL DEFAULT 'JOINED',
    -- Waitlist ordering. NULL for JOINED rows.
    position    INTEGER,
    joined_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    left_at     TIMESTAMPTZ,
    removed_by_host BOOLEAN  NOT NULL DEFAULT FALSE,

    CONSTRAINT chk_participant_status
        CHECK (status IN ('JOINED', 'WAITLISTED', 'LEFT', 'REMOVED'))
);

-- The database-level guarantee that one user cannot occupy two slots in the
-- same game, regardless of what the service layer does.
CREATE UNIQUE INDEX uq_event_participant_active
    ON event_participants (event_id, user_id)
    WHERE status IN ('JOINED', 'WAITLISTED');

CREATE INDEX idx_participants_event ON event_participants (event_id, status);
CREATE INDEX idx_participants_user ON event_participants (user_id, status);

-- ---------------------------------------------------------------------------
-- Safety: report / block. Arranging for strangers to meet in physical places
-- needs more than a liability waiver.
-- ---------------------------------------------------------------------------
CREATE TABLE user_reports (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reporter_user_id   BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    reported_user_id   BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    event_id           BIGINT       REFERENCES events (id) ON DELETE SET NULL,
    reason             VARCHAR(40)  NOT NULL,
    details            TEXT,
    status             VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    reviewed_by_user_id BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    reviewed_at        TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT chk_report_status CHECK (status IN ('OPEN', 'ACTIONED', 'DISMISSED')),
    CONSTRAINT chk_report_not_self CHECK (reporter_user_id <> reported_user_id)
);

CREATE INDEX idx_reports_status ON user_reports (status, created_at DESC);

CREATE TABLE user_blocks (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    blocker_user_id  BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    blocked_user_id  BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_user_block UNIQUE (blocker_user_id, blocked_user_id),
    CONSTRAINT chk_block_not_self CHECK (blocker_user_id <> blocked_user_id)
);
