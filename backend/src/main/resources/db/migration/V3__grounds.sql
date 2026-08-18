-- ---------------------------------------------------------------------------
-- V3: Grounds — user-scouted, admin-approved, geo-indexed.
-- ---------------------------------------------------------------------------

CREATE TABLE grounds (
    id                          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                        VARCHAR(160) NOT NULL,
    description                 TEXT,

    address_line                VARCHAR(255),
    city                        VARCHAR(120),
    region                      VARCHAR(120),
    country                     VARCHAR(120),
    postal_code                 VARCHAR(24),

    -- GEOGRAPHY (not GEOMETRY): distances come back in metres on a sphere,
    -- so ST_DWithin(:point, 10000) means 10km without any projection maths.
    location                    GEOGRAPHY(POINT, 4326) NOT NULL,

    has_lighting                BOOLEAN      NOT NULL DEFAULT FALSE,
    has_parking                 BOOLEAN      NOT NULL DEFAULT FALSE,
    has_restrooms               BOOLEAN      NOT NULL DEFAULT FALSE,
    has_water                   BOOLEAN      NOT NULL DEFAULT FALSE,

    is_free                     BOOLEAN      NOT NULL DEFAULT TRUE,
    cost_note                   VARCHAR(255),
    opening_hours               VARCHAR(255),

    photo_urls                  TEXT[]       NOT NULL DEFAULT '{}',

    status                      VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    submitted_by_user_id        BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    reviewed_by_user_id         BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    reviewed_at                 TIMESTAMPTZ,
    rejection_reason            TEXT,

    -- Set at submission time by a 75m proximity check against approved
    -- grounds. Surfaced in the admin queue as "possible duplicate of X".
    possible_duplicate_of_id    BIGINT       REFERENCES grounds (id) ON DELETE SET NULL,

    created_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT chk_grounds_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_grounds_not_dup_of_self CHECK (possible_duplicate_of_id IS DISTINCT FROM id)
);

-- The index that makes radius search fast. Without it, every feed query is a
-- full table scan computing distance to every ground in the database.
CREATE INDEX idx_grounds_location ON grounds USING GIST (location);
CREATE INDEX idx_grounds_status ON grounds (status);
CREATE INDEX idx_grounds_submitted_by ON grounds (submitted_by_user_id);
CREATE INDEX idx_grounds_city ON grounds (LOWER(city));

-- ---------------------------------------------------------------------------
-- Ground <-> Sport, many-to-many.
--
-- A school campus with a badminton hall, a basketball court and an open field
-- is ONE ground with three rows here, not three grounds. Court count and
-- surface belong on the relationship, not on the ground.
-- ---------------------------------------------------------------------------
CREATE TABLE ground_sports (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ground_id     BIGINT       NOT NULL REFERENCES grounds (id) ON DELETE CASCADE,
    sport_id      BIGINT       NOT NULL REFERENCES sports (id)  ON DELETE CASCADE,
    court_count   INTEGER      NOT NULL DEFAULT 1,
    surface_type  VARCHAR(40),
    is_indoor     BOOLEAN      NOT NULL DEFAULT FALSE,
    notes         VARCHAR(255),

    -- A host can flag "this ground also does X"; it waits for review rather
    -- than letting anyone silently extend someone else's approved ground.
    status        VARCHAR(20)  NOT NULL DEFAULT 'APPROVED',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT uq_ground_sport UNIQUE (ground_id, sport_id),
    CONSTRAINT chk_ground_sports_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_ground_sports_courts CHECK (court_count >= 1)
);

CREATE INDEX idx_ground_sports_ground ON ground_sports (ground_id);
CREATE INDEX idx_ground_sports_sport ON ground_sports (sport_id);

-- ---------------------------------------------------------------------------
-- Geocoding cache. Nominatim's usage policy expects us not to hammer it, and
-- the same addresses get looked up repeatedly during development.
-- ---------------------------------------------------------------------------
CREATE TABLE geocode_cache (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    query_hash    VARCHAR(64)  NOT NULL UNIQUE,
    query_text    TEXT         NOT NULL,
    latitude      DOUBLE PRECISION,
    longitude     DOUBLE PRECISION,
    display_name  TEXT,
    hit_count     INTEGER      NOT NULL DEFAULT 1,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_used_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
