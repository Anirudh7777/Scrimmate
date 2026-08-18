-- ---------------------------------------------------------------------------
-- V2: The sports catalog — seeded, but community-extensible.
--
-- The hard problem here is not "let users add sports". It is keeping the
-- catalog clean six months later, when people have submitted "Foot Ball",
-- "soccer", "FOOTBALL" and "footy". Three defences, in order:
--   1. slug normalisation      -> exact-match dedup
--   2. sport_aliases           -> known synonyms resolve silently
--   3. pg_trgm similarity      -> near-misses get flagged for an admin
-- and when all three miss, the admin has a MERGE action (not just
-- approve/reject) that folds a duplicate into the canonical sport.
-- ---------------------------------------------------------------------------

CREATE TABLE sports (
    id                        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                      VARCHAR(80)  NOT NULL,
    slug                      VARCHAR(80)  NOT NULL UNIQUE,
    icon_key                  VARCHAR(40),
    category                  VARCHAR(20)  NOT NULL DEFAULT 'OTHER',

    default_min_players       INTEGER      NOT NULL DEFAULT 2,
    default_max_players       INTEGER      NOT NULL DEFAULT 22,
    typical_duration_minutes  INTEGER      NOT NULL DEFAULT 60,

    supports_indoor           BOOLEAN      NOT NULL DEFAULT TRUE,
    supports_outdoor          BOOLEAN      NOT NULL DEFAULT TRUE,

    status                    VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    -- Seeded sports are the six we launch with. They cannot be deleted or
    -- merged away, which stops an admin from accidentally nuking Football.
    is_seeded                 BOOLEAN      NOT NULL DEFAULT FALSE,

    submitted_by_user_id      BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    reviewed_by_user_id       BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    reviewed_at               TIMESTAMPTZ,
    rejection_reason          TEXT,

    -- Set when an admin merges this sport into another. Rows are kept rather
    -- than deleted so old links and bookmarks still resolve.
    merged_into_sport_id      BIGINT       REFERENCES sports (id) ON DELETE SET NULL,

    -- Denormalised popularity counter; drives filter-chip ordering.
    event_count               INTEGER      NOT NULL DEFAULT 0,

    created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT chk_sports_status   CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'MERGED')),
    CONSTRAINT chk_sports_category CHECK (category IN ('RACQUET', 'TEAM_BALL', 'BAT_AND_BALL', 'OTHER')),
    CONSTRAINT chk_sports_players  CHECK (default_min_players >= 1
                                     AND default_max_players >= default_min_players),
    CONSTRAINT chk_sports_not_merged_into_self CHECK (merged_into_sport_id IS DISTINCT FROM id)
);

-- Trigram index: powers `similarity(slug, :candidate) > 0.4` on submission.
-- Without this the fuzzy check is a sequential scan over the whole catalog.
CREATE INDEX idx_sports_slug_trgm ON sports USING GIN (slug gin_trgm_ops);
CREATE INDEX idx_sports_status ON sports (status);
CREATE INDEX idx_sports_event_count ON sports (event_count DESC);

-- ---------------------------------------------------------------------------
-- Aliases: "soccer" resolves to football silently, with no error shown to
-- the user. Populated by the seed AND by every admin merge.
-- ---------------------------------------------------------------------------
CREATE TABLE sport_aliases (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sport_id    BIGINT       NOT NULL REFERENCES sports (id) ON DELETE CASCADE,
    alias_slug  VARCHAR(80)  NOT NULL UNIQUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_sport_aliases_sport ON sport_aliases (sport_id);

-- ---------------------------------------------------------------------------
-- Formats: the filter people actually want.
-- "Football" is nearly meaningless — 5-a-side and 11-a-side are different
-- commitments, venues and player counts. Same for box cricket vs T20.
-- ---------------------------------------------------------------------------
CREATE TABLE sport_formats (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sport_id          BIGINT       NOT NULL REFERENCES sports (id) ON DELETE CASCADE,
    name              VARCHAR(60)  NOT NULL,
    players_per_side  INTEGER,
    total_players     INTEGER      NOT NULL,
    is_default        BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order        INTEGER      NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uq_sport_format_name UNIQUE (sport_id, name),
    CONSTRAINT chk_format_total CHECK (total_players >= 2)
);

-- At most one default format per sport.
CREATE UNIQUE INDEX idx_sport_formats_one_default
    ON sport_formats (sport_id)
    WHERE is_default = TRUE;

CREATE INDEX idx_sport_formats_sport ON sport_formats (sport_id, sort_order);

-- ---------------------------------------------------------------------------
-- A user's sports and self-rated level.
-- Universal 3-tier for v1. Real scales (NTRP for tennis, DUPR for pickleball)
-- are deliberately deferred — see README "Decisions & tradeoffs".
-- ---------------------------------------------------------------------------
CREATE TABLE user_sports (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id       BIGINT       NOT NULL REFERENCES users (id)  ON DELETE CASCADE,
    sport_id      BIGINT       NOT NULL REFERENCES sports (id) ON DELETE CASCADE,
    skill_level   VARCHAR(20)  NOT NULL DEFAULT 'BEGINNER',
    years_playing INTEGER,
    is_primary    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uq_user_sport UNIQUE (user_id, sport_id),
    CONSTRAINT chk_user_sports_skill
        CHECK (skill_level IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED'))
);

CREATE INDEX idx_user_sports_user ON user_sports (user_id);
CREATE INDEX idx_user_sports_sport ON user_sports (sport_id);
