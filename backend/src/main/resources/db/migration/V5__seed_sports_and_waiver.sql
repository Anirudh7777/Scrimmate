-- ---------------------------------------------------------------------------
-- V5: Seed the launch catalog and waiver v1.
-- Reference data, so it lives in a migration rather than a dev-only seeder.
-- ---------------------------------------------------------------------------

-- ---------------------------------------------------------------------------
-- Liability waiver, version 1.
--
-- NOTE: This is placeholder text for a portfolio project. A waiver checkbox
-- reduces risk, it does not eliminate it, and enforceability varies a lot by
-- jurisdiction — some will not let you waive liability for negligence at all.
-- Before this ever goes in front of real people playing real sports, have an
-- actual lawyer write the waiver and terms.
-- ---------------------------------------------------------------------------
INSERT INTO waiver_versions (version, is_current, body_markdown) VALUES (
1, TRUE,
$WAIVER$
## Assumption of Risk and Release of Liability

**Please read carefully. You must accept this to use ScrimMate.**

### 1. Voluntary participation
Sports and physical recreation carry inherent risks, including but not limited
to sprains, fractures, concussion, heat illness, collision with other players
or equipment, and in rare cases serious or permanent injury. You participate
in any activity arranged through ScrimMate entirely voluntarily and at your
own risk.

### 2. We do not inspect, own, or operate any venue
Grounds listed on ScrimMate are submitted by members of the community. Our
review checks that a listing is plausible, public, and not a duplicate. It is
**not** a safety inspection. We do not own, control, maintain, or inspect any
playing surface, lighting, equipment, or facility, and we make no
representation that any venue is safe, available, lawful to use, or suitable
for your activity. **You are responsible for assessing a venue before you
play.**

### 3. We do not vet other participants
ScrimMate does not perform background checks on its users. Skill levels are
self-reported and may be inaccurate. You are responsible for your own
decisions about who you play with and where you meet.

### 4. Release
To the fullest extent permitted by law, you release ScrimMate, its operators
and contributors from claims for injury, illness, death, loss or property
damage arising from your participation in any activity organised, discovered
or arranged through this service, whether caused by a venue's condition, the
conduct of other participants, or your own actions.

### 5. Your responsibilities
- Do not play through injury or beyond your physical ability.
- Bring appropriate equipment and protective gear.
- Confirm you have permission to use a venue and that any fees are paid.
- Follow the rules of the venue and applicable local law.
- If you are under 18, do not use this service without a parent or guardian.

### 6. Emergencies
In an emergency, contact your local emergency services. ScrimMate provides no
medical, emergency, or supervisory service of any kind.

### 7. Insurance
You are responsible for your own health and accident insurance. ScrimMate
provides none.

By checking the box at sign-up you confirm you have read, understood, and
agreed to the above, and that you are at least 18 years old.
$WAIVER$
);

-- ---------------------------------------------------------------------------
-- The six launch sports.
-- ---------------------------------------------------------------------------
INSERT INTO sports (name, slug, icon_key, category, default_min_players,
                    default_max_players, typical_duration_minutes,
                    supports_indoor, supports_outdoor, status, is_seeded)
VALUES
  ('Badminton',  'badminton',  'badminton',  'RACQUET',      2,  4,  60, TRUE,  TRUE,  'APPROVED', TRUE),
  ('Cricket',    'cricket',    'cricket',    'BAT_AND_BALL', 12, 22, 180, TRUE,  TRUE,  'APPROVED', TRUE),
  ('Football',   'football',   'football',   'TEAM_BALL',    10, 22,  90, TRUE,  TRUE,  'APPROVED', TRUE),
  ('Basketball', 'basketball', 'basketball', 'TEAM_BALL',     6, 10,  60, TRUE,  TRUE,  'APPROVED', TRUE),
  ('Tennis',     'tennis',     'tennis',     'RACQUET',       2,  4,  90, TRUE,  TRUE,  'APPROVED', TRUE),
  ('Pickleball', 'pickleball', 'pickleball', 'RACQUET',       2,  4,  60, TRUE,  TRUE,  'APPROVED', TRUE);

-- ---------------------------------------------------------------------------
-- Formats. Bold/default choices reflect what people actually organise:
-- pickup football is overwhelmingly 5-a-side, pickup cricket is box cricket.
-- ---------------------------------------------------------------------------
INSERT INTO sport_formats (sport_id, name, players_per_side, total_players, is_default, sort_order)
SELECT s.id, f.name, f.pps, f.total, f.is_default, f.sort_order
FROM sports s
JOIN (VALUES
    -- Badminton
    ('badminton',  'Singles',            1,  2, FALSE, 1),
    ('badminton',  'Doubles',            2,  4, TRUE,  2),
    -- Cricket
    ('cricket',    'Box / Indoor (6s)',  6, 12, TRUE,  1),
    ('cricket',    'Tape ball (8s)',     8, 16, FALSE, 2),
    ('cricket',    'T20 (11s)',         11, 22, FALSE, 3),
    -- Football
    ('football',   '5-a-side',           5, 10, TRUE,  1),
    ('football',   '7-a-side',           7, 14, FALSE, 2),
    ('football',   '11-a-side',         11, 22, FALSE, 3),
    -- Basketball
    ('basketball', '3v3',                3,  6, FALSE, 1),
    ('basketball', '5v5',                5, 10, TRUE,  2),
    -- Tennis
    ('tennis',     'Singles',            1,  2, FALSE, 1),
    ('tennis',     'Doubles',            2,  4, TRUE,  2),
    -- Pickleball
    ('pickleball', 'Singles',            1,  2, FALSE, 1),
    ('pickleball', 'Doubles',            2,  4, TRUE,  2)
) AS f(sport_slug, name, pps, total, is_default, sort_order)
  ON f.sport_slug = s.slug;

-- ---------------------------------------------------------------------------
-- Aliases. These are the submissions we expect and want to resolve silently
-- rather than fragment the catalog over.
--
-- "soccer" -> football matters more than it looks: this app's likely audience
-- spans the US and South Asia, who use different words for the same game.
-- ---------------------------------------------------------------------------
INSERT INTO sport_aliases (sport_id, alias_slug)
SELECT s.id, a.alias
FROM sports s
JOIN (VALUES
    ('football',   'soccer'),
    ('football',   'footy'),
    ('football',   'futbol'),
    ('football',   'football-soccer'),
    ('football',   'five-a-side'),
    ('basketball', 'bball'),
    ('basketball', 'hoops'),
    ('basketball', 'basket-ball'),
    ('badminton',  'badders'),
    ('badminton',  'shuttle'),
    ('badminton',  'shuttlecock'),
    ('badminton',  'bad-minton'),
    ('pickleball', 'pickle'),
    ('pickleball', 'pickle-ball'),
    ('cricket',    'gully-cricket'),
    ('cricket',    'box-cricket'),
    ('cricket',    'tape-ball-cricket'),
    ('tennis',     'lawn-tennis')
) AS a(sport_slug, alias)
  ON a.sport_slug = s.slug;
