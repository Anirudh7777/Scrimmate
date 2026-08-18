# Pickup Sports Platform — Build Plan

**Working name ideas:** ScrimMate · PitchUp · Huddle · SidelineUp · GameOn
*(ScrimMate is my pick — short, available-sounding, and obviously sports-related.)*

**One-line pitch:** Find people to play with, discover verified grounds near you, and join pickup games at your skill level.

---

## 1. Why this project is a good portfolio piece

Most portfolio projects are CRUD apps wearing a costume. This one has three genuinely non-trivial engineering problems that make for strong interview conversation and a strong LinkedIn post:

1. **Geospatial search** — "show me events within 10km of where I am" is not a `WHERE` clause; it needs real geo indexing.
2. **Concurrent capacity control** — two people hitting "Join" on the last slot of a 10-person game at the same time. This is a genuine race condition, and solving it properly (not with a naive read-then-write) is a legitimately senior-level talking point.
3. **Two kinds of duplicate detection** — spatial (someone submits "Central Park Court 3" when an approved ground sits 20m away) and textual (someone submits "Foot Ball" when Football exists). Two different Postgres extensions, two different similarity problems, one moderation queue.
4. **A user-extensible taxonomy that doesn't rot** — letting users add sports is easy; keeping the catalog clean six months later is the actual engineering problem, and it's solved with alias resolution plus an admin merge action.

Add the liability-waiver versioning problem (below) and you have five things to actually talk about, instead of "I built a CRUD app with login."

---

## 2. Tech stack (decided)

| Layer | Choice | Why this one |
|---|---|---|
| Backend | **Java 21 + Spring Boot 3.3** | Directly reinforces your PNC + Cognizant experience. Recruiters scanning your profile see consistency. |
| Security | **Spring Security + JWT** (access + refresh tokens), BCrypt | Standard, and you already list it. |
| Data access | **Spring Data JPA + Hibernate** | On your resume already. |
| Database | **PostgreSQL 16 + PostGIS extension** | PostGIS is what makes the geo search real instead of faked with math in Java. Big differentiator. |
| Frontend | **React 18 + TypeScript + Vite** | Matches your headline. Vite over CRA — CRA is deprecated and reviewers notice. |
| UI | **Tailwind CSS + shadcn/ui** | Fast, looks modern, avoids the "bootstrap default theme" portfolio smell. |
| Data fetching | **TanStack Query** | Caching, retries, optimistic updates — shows you know more than raw `fetch`. |
| Forms | **React Hook Form + Zod** | Shared validation schema, clean. |
| Maps | **Leaflet + OpenStreetMap tiles** | Free, no API key, no billing surprises. Google Maps requires a credit card and will silently break your demo when credits lapse. |
| Geocoding | **Nominatim** (OSM), self-throttled | Free address → lat/lng. Cache results in your own DB to stay within usage policy. |
| Image uploads | **Cloudinary free tier** | Ground photos. Avoids S3 IAM setup for a demo. |
| Text search | **pg_trgm** (Postgres extension) | Fuzzy matching for sport-name dedup. No Elasticsearch needed at this scale. |
| Testing | **JUnit 5, Mockito, Testcontainers, MockMvc** | Testcontainers spins a real Postgres+PostGIS for integration tests — very strong signal. |
| CI | **GitHub Actions** | Build + test on every push, badge in the README. |
| Local dev | **Docker Compose** (Postgres+PostGIS, backend, frontend) | One-command setup. Reviewers who can run your project in 30 seconds actually run it. |
| Deploy | **Frontend: Vercel · Backend: Render · DB: Neon** | All free tier, all give you a public URL. Neon supports PostGIS. |

**Deliberately NOT included in v1:** Kafka, microservices, Redis, Kubernetes. A single well-built Spring Boot modular monolith is the correct architecture at this scale, and saying so in your README ("I chose a modular monolith because…") reads as more senior than resume-driven over-engineering.

---

## 3. Data model

```
users
  id, email (unique), password_hash, display_name, phone,
  avatar_url, role (USER | ADMIN),
  home_lat, home_lng, home_city,
  waiver_version_accepted, waiver_accepted_at, waiver_accepted_ip,
  is_active, created_at, updated_at

sports                              -- catalog: seeded + user-extensible
  id, name, slug (unique),          -- slug is what dedup runs against
  icon_key,
  category (RACQUET | TEAM_BALL | BAT_AND_BALL | OTHER),
  default_min_players, default_max_players,
  typical_duration_minutes,
  supports_indoor, supports_outdoor,
  status (PENDING | APPROVED | REJECTED),
  is_seeded,                        -- true for the launch 6; cannot be deleted
  submitted_by_user_id, reviewed_by_user_id, reviewed_at, rejection_reason,
  merged_into_sport_id,             -- set when admin merges a duplicate
  event_count,                      -- denormalized, drives popularity sort
  created_at

sport_aliases                       -- "soccer" -> football, "hoops" -> basketball
  id, sport_id, alias_slug (unique)

sport_formats                       -- how many people actually play
  id, sport_id, name,               -- "Doubles", "5-a-side", "T20", "3v3"
  players_per_side, total_players,
  is_default
  UNIQUE (sport_id, name)

user_sports                         -- a user's sports + self-rated level
  user_id, sport_id,
  skill_level (BEGINNER | INTERMEDIATE | ADVANCED),
  years_playing, is_primary
  UNIQUE (user_id, sport_id)

ground_sports                       -- one ground hosts many sports
  ground_id, sport_id,
  court_count, surface_type, notes
  UNIQUE (ground_id, sport_id)

grounds
  id, name, description,
  address_line, city, state, country, postal_code,
  location GEOGRAPHY(POINT, 4326),  -- PostGIS column, GiST-indexed
  surface_type, has_lighting, has_parking, has_restrooms,
  is_free, cost_note, opening_hours,
  photo_urls (array),
  status (PENDING | APPROVED | REJECTED),
  submitted_by_user_id,
  reviewed_by_user_id, reviewed_at, rejection_reason,
  possible_duplicate_of_ground_id,  -- set by proximity check on submit
  created_at, updated_at

events
  id, title, sport_id, sport_format_id (nullable), ground_id, host_user_id,
  starts_at, ends_at,
  capacity, min_players,
  skill_level (BEGINNER | INTERMEDIATE | ADVANCED | ALL_WELCOME),
  cost_per_head, notes,
  status (OPEN | FULL | CANCELLED | COMPLETED),
  version,                          -- @Version, optimistic locking
  created_at, updated_at

event_participants
  id, event_id, user_id,
  status (JOINED | WAITLISTED | LEFT),
  position,                         -- waitlist ordering
  joined_at, left_at
  UNIQUE (event_id, user_id)        -- DB-level guard against double-join

waiver_versions
  id, version, body_markdown, effective_from, is_current

admin_audit_log
  id, admin_user_id, action, entity_type, entity_id, reason, created_at
```

**Key indexes:**
- `CREATE INDEX idx_grounds_location ON grounds USING GIST (location);` — this is the one that makes radius search fast.
- `CREATE INDEX idx_sports_slug_trgm ON sports USING GIN (slug gin_trgm_ops);` — powers fuzzy duplicate detection on sport submission (needs the `pg_trgm` extension).
- `idx_events_starts_at`, `idx_events_ground_id`, `idx_events_sport_id`, `idx_grounds_status`, `idx_ground_sports_sport_id`

Two Postgres extensions carry real weight here: **PostGIS** for "grounds near me" and **pg_trgm** for "is this submitted sport just a misspelling of one we already have." Both are one-line migrations and both solve problems that are genuinely annoying in application code.

---

## 4. Feature breakdown

### 4.1 Accounts & liability waiver
- Email/password signup, JWT auth, refresh token rotation.
- **Waiver is a required, explicitly-checked checkbox at signup** — not a pre-ticked box, not buried in a link. You store which *version* they accepted, the timestamp, and the IP.
- Waiver text is versioned in the DB. When you publish a new version, users are re-prompted at next login before they can join anything. This versioning detail is the part almost nobody builds, and it's worth one line in your LinkedIn post.
- The waiver is also re-shown as a short reminder line on the event join confirmation ("You're joining at your own risk").

> ⚠️ **Important:** a waiver checkbox reduces risk, it doesn't eliminate it, and enforceability varies a lot by jurisdiction — in some places you can't waive liability for negligence at all. For a portfolio project this is completely fine. If you ever put this in front of real users playing real sports, get an actual lawyer to write the waiver and terms. I'm not one, and neither is a template you find online.

### 4.2 Sports catalog (seeded + community-extensible)

**Launch with these six, seeded and locked (`is_seeded = true`):**

| Sport | Category | Players | Typical | Formats shipped |
|---|---|---|---|---|
| Badminton | Racquet | 2–4 | 60 min | Singles (2), **Doubles (4)** |
| Cricket | Bat & ball | 12–22 | 180 min | **Box/Indoor 6-a-side (12)**, Tape ball 8-a-side (16), T20 11-a-side (22) |
| Football | Team ball | 10–22 | 90 min | **5-a-side (10)**, 7-a-side (14), 11-a-side (22) |
| Basketball | Team ball | 6–10 | 60 min | 3v3 (6), **5v5 (10)** |
| Tennis | Racquet | 2–4 | 90 min | Singles (2), **Doubles (4)** |
| Pickleball | Racquet | 2–4 | 60 min | Singles (2), **Doubles (4)** |

*(Bold = default format. Defaults auto-fill the capacity field when a host picks a sport — a host choosing Badminton shouldn't have to think about whether to type 4.)*

**Why formats matter:** "football" is close to meaningless as a filter. 5-a-side and 11-a-side are different commitments, different venues, different player counts. Same for box cricket vs T20. Formats are the filter people actually want, and they're the thing competing apps usually get wrong by treating sport as a flat string.

**Adding a new sport — the submission flow:**

1. User types a sport name (in their profile, or inline while creating an event).
2. **Slugify and check for an exact hit** against `sports.slug` *and* `sport_aliases.alias_slug`. If found, silently resolve to the existing sport — the user never sees a "duplicate!" error, it just works. Seed aliases: `soccer → football`, `footy → football`, `hoops`/`bball → basketball`, `shuttle`/`badders → badminton`, `pickle → pickleball`, `gully cricket` → cricket.
3. **No exact hit → fuzzy check** with `pg_trgm`: `SELECT * FROM sports WHERE similarity(slug, :newSlug) > 0.4`. A match flags the submission for admin review as a possible duplicate ("*volleyball* is 87% similar to submitted *volley ball*").
4. Sport is created as `PENDING`, with the submitter prompted for min/max players and typical duration.
5. **Critical UX decision:** a pending sport is *usable immediately by its submitter* — they can create their event right away — but it does **not** appear in the global sport filter list or browse dropdown until an admin approves it. Blocking someone from creating their volleyball game for three days while they wait on moderation would kill the app. The event stays discoverable via the location feed the whole time.
6. Admin queue offers three actions, not two: **Approve** · **Reject** (with reason) · **Merge into existing** — merging writes a `sport_aliases` row, repoints every event and `user_sports` row to the canonical sport, and sets `merged_into_sport_id`. Merge is the action that keeps the catalog clean over time, and it's the one most people forget to build.

**Skill levels:** universal three-tier (Beginner / Intermediate / Advanced) across all sports for v1. Real sports have their own scales — NTRP for tennis (1.0–7.0), DUPR for pickleball (2.0–8.0) — and a `rating_scale` column on `sports` leaves the door open, but shipping six different rating systems in v1 is scope you don't need. Note the decision in the README; interviewers like seeing a deferred-complexity call written down.

### 4.3 Grounds (scout + submit + approve)
- Any logged-in user can submit a ground: name, **which sports it supports (multi-select, with court count and surface per sport)**, address, photos, amenities.
- One ground genuinely does host multiple sports — a school campus with a badminton hall, a basketball court and an open field is one ground with three `ground_sports` rows, not three grounds. Getting this right is why `ground_sports` carries `court_count` and `surface_type` rather than the ground itself.
- Address is geocoded to lat/lng on submit; user can drag a pin on the map to correct it.
- **Duplicate detection on submit:** run `ST_DWithin(location, :newPoint, 75)` against approved grounds. If a match exists, flag `possible_duplicate_of_ground_id` and surface it to the admin in the review queue ("Possible duplicate of *Central Park Court*, 22m away").
- Submission lands in `PENDING`. It is invisible in search and cannot host events until approved.
- **Admin queue:** list of pending grounds with map preview, photos, duplicate flag, and Approve / Reject (with reason). Every action writes to `admin_audit_log`.
- Rejection reason is emailed/shown to the submitter so they can fix and resubmit.

### 4.4 Events
- Host picks: an **approved** ground, **sport → format**, date/time, **capacity** (max players), **skill level**, cost per head, notes.
- Picking a sport auto-fills the format dropdown, and picking a format auto-fills capacity (Badminton → Doubles → 4). Host can still override capacity — plenty of real games are 3-a-side because that's who showed up.
- The ground's sport list filters the picker: selecting a tennis-only ground won't offer cricket. If the sport a host wants isn't listed on that ground, they can flag it and the ground gets a pending `ground_sports` addition for admin review.
- Others browse and **Join**. When `joined_count == capacity`, status flips to `FULL` and further joins go to a **waitlist** with ordering.
- When someone leaves, the top waitlisted person is auto-promoted.
- Host can cancel; all participants are notified.
- Skill level is advisory but filterable, so a beginner isn't accidentally signing up for a competitive game.

**The concurrency problem (build this properly, it's your best interview story):**
Naive implementation is `SELECT count(*) → if < capacity → INSERT`. Under concurrent requests this over-fills the game. Three viable fixes, pick one and document why:
1. **Pessimistic lock** — `SELECT ... FOR UPDATE` on the event row inside the join transaction. Simplest, correct, slightly serializes joins per event. **This is the one I'd ship.**
2. **Optimistic lock** — `@Version` on `Event`, retry on `OptimisticLockException`.
3. **Atomic conditional insert** — `INSERT ... SELECT ... WHERE (SELECT count(*) ...) < capacity`, letting the DB decide.

Write a test that fires 50 concurrent join requests at a 10-slot event and asserts exactly 10 `JOINED` + 40 `WAITLISTED`. That test in your README is more convincing than any bullet point.

### 4.5 Location-based discovery
- Browser Geolocation API asks permission on first visit; fall back to a manual city/postcode search if denied (never hard-block the app on location permission).
- Feed query: events within *N* km, filtered by **sport, format**, date range, skill level, and "has open slots."
- Backend uses PostGIS:
  ```sql
  SELECT e.*, s.name AS sport_name, f.name AS format_name,
         ST_Distance(g.location, :userPoint) AS distance_m
  FROM events e
  JOIN grounds g ON g.id = e.ground_id
  JOIN sports  s ON s.id = e.sport_id
  LEFT JOIN sport_formats f ON f.id = e.sport_format_id
  WHERE g.status = 'APPROVED'
    AND e.status  = 'OPEN'
    AND e.starts_at > now()
    AND (:sportIds  IS NULL OR e.sport_id = ANY(:sportIds))
    AND (:formatIds IS NULL OR e.sport_format_id = ANY(:formatIds))
    AND ST_DWithin(g.location, :userPoint, :radiusMeters)
  ORDER BY distance_m;
  ```
- Sport filter chips are ordered by `event_count` in the user's area, not alphabetically — in the Bay Area that surfaces pickleball and basketball first; in Hyderabad it surfaces cricket and badminton. Same code, locally relevant result.
- Two views: **list** (sorted by distance) and **map** (Leaflet pins, clustered).

---

## 5. API surface (v1)

```
POST   /api/auth/register            { email, password, displayName, waiverVersion }
POST   /api/auth/login
POST   /api/auth/refresh
GET    /api/auth/me

GET    /api/waiver/current
POST   /api/waiver/accept            { version }

GET    /api/sports                               -- approved, + my own pending
GET    /api/sports/popular?lat&lng               -- ordered by local event_count
POST   /api/sports                               -- creates PENDING, or resolves
                                                 --   to an existing sport/alias
GET    /api/sports/{id}/formats
POST   /api/sports/{id}/formats                  -- host-proposed custom format

GET    /api/admin/sports/pending                 -- ADMIN, w/ similarity scores
POST   /api/admin/sports/{id}/approve            -- ADMIN
POST   /api/admin/sports/{id}/reject             -- ADMIN  { reason }
POST   /api/admin/sports/{id}/merge              -- ADMIN  { targetSportId }

GET    /api/grounds?lat&lng&radiusKm&sportId    -- approved only
POST   /api/grounds                             -- creates PENDING
GET    /api/grounds/{id}
GET    /api/grounds/mine                        -- my submissions + their status

GET    /api/admin/grounds/pending                -- ADMIN
POST   /api/admin/grounds/{id}/approve           -- ADMIN
POST   /api/admin/grounds/{id}/reject            -- ADMIN  { reason }

GET    /api/events?lat&lng&radiusKm&sportId&formatId&skill&from&to&openOnly
POST   /api/events
GET    /api/events/{id}
PATCH  /api/events/{id}                          -- host only
POST   /api/events/{id}/cancel                   -- host only
POST   /api/events/{id}/join                     -- returns JOINED or WAITLISTED
DELETE /api/events/{id}/leave
GET    /api/events/mine                          -- hosting + joined
```

Ship with **springdoc-openapi** so `/swagger-ui.html` is live on the deployed URL. A working Swagger page is a genuinely good screenshot for the post.

---

## 6. Build phases (~4 weeks part-time)

| Phase | Days | What ships |
|---|---|---|
| **0 — Foundation** | 2 | Repo, Docker Compose (Postgres+PostGIS), Flyway migrations, GitHub Actions CI, base entities |
| **1 — Auth + waiver** | 4 | Register/login/refresh, JWT filter, role-based access, versioned waiver + acceptance record |
| **2 — Sports catalog** | 3 | Seed the 6 sports + formats + aliases, submission endpoint with slug/alias resolution, `pg_trgm` fuzzy dedup, admin approve/reject/**merge**, user sport preferences |
| **3 — Grounds** | 5 | Submit ground w/ multi-sport selection, geocode + map pin, photo upload, PENDING flow, admin queue, duplicate proximity check, audit log |
| **4 — Events** | 6 | Create/edit/cancel with sport→format→capacity cascade, join/leave, waitlist, **concurrency-safe join + the 50-request test**, host controls |
| **5 — Discovery** | 4 | Geolocation permission flow, PostGIS radius query, sport/format filter chips, list view, Leaflet map with clustering |
| **6 — Polish & ship** | 4 | Empty/loading/error states, mobile responsive pass, seed data (~30 grounds, ~50 events **spread across all 6 sports**), README + architecture diagram, deploy, 60-second demo video |

**Ship at the end of Phase 5. Post it. Then** do stretch features as a second post.

---

## 7. Stretch features (the follow-up post)

- In-app chat per event (WebSocket / STOMP over SockJS — Spring supports this natively)
- Push/email notifications: event reminder 2h before, waitlist promotion, cancellation
- Post-game attendance confirmation + no-show tracking → a reliability score
- Player skill endorsements ("3 people confirmed this player is Intermediate")
- Recurring events ("every Tuesday 7pm")
- Ground ratings & reviews from people who actually played there
- Sport-specific rating scales (NTRP for tennis, DUPR for pickleball) mapped onto the universal three-tier
- Equipment field per event ("I'll bring 2 rackets and shuttles" / "bring your own bat")
- Redis caching on the geo feed
- If you want the Kafka line: emit domain events (`EventCreated`, `PlayerJoined`, `GroundApproved`) to Kafka and have a separate consumer build an analytics dashboard — **this is where your Business Analytics master's actually gets to show up**, and it justifies the extra service instead of bolting it on for no reason.

---

## 8. Things that will bite you (plan for them now)

| Risk | Mitigation |
|---|---|
| Nominatim rate limits / blocks you | Cache every geocode result in your DB; set a proper `User-Agent`; throttle to 1 req/sec; debounce the address field |
| Render free tier cold starts (~50s) | Mention it in the README; or add a GitHub Action cron ping every 14 min |
| Empty app looks dead in the demo | Seed script with realistic grounds and future-dated events. **Do not skip this** — an empty app kills a demo |
| User denies location permission | Always provide manual city search as a fallback path |
| Timezones | Store everything UTC (`TIMESTAMPTZ`), convert at the UI layer only. Getting this wrong is the #1 bug in event apps |
| Spam ground submissions | Rate-limit submissions per user per day; the approval queue already covers the rest |
| **Sport catalog fragmentation** — "Foot Ball", "soccer", "FOOTBALL", "футбол" all become separate sports and the filter list turns to mush | Slug normalization → alias lookup → `pg_trgm` fuzzy flag → admin **merge** action. This is the single most important thing to get right about user-added sports; every catalog that skips it degrades within weeks |
| Someone submits a joke sport ("competitive napping") | It sits in PENDING and never reaches the global list. Their own event still works. No harm done |
| A pending sport's event is invisible and the submitter thinks it's broken | Show them a clear badge: "Volleyball is awaiting approval — your event is live and findable, the sport will appear in filters once reviewed" |
| Personal safety (real strangers meeting up) | Public grounds only, event visibility is public, host can see participant profiles. Worth a paragraph in the README — showing you thought about user safety, not just endpoints |

---

## 9. The LinkedIn post angle

Don't post "I built a sports app with React and Spring Boot." Everyone posts that. Lead with a problem and a number:

> *I moved to a new city and it took me three weeks to find people to play football with. So I built ScrimMate.*
>
> The interesting part wasn't the CRUD. It was the race condition: when two people tap "Join" on the last slot of a 10-person game at the same moment, a naive implementation puts 11 people on a 10-person pitch. I fixed it with pessimistic row locking and wrote a test that fires 50 concurrent joins and asserts exactly 10 make it in.
>
> Other things I learned building it: PostGIS radius queries, why I versioned the liability waiver, and why I deliberately did *not* use microservices.
>
> Live demo → [link] · Code → [github]

**Post checklist:** live URL that works · GitHub link · 60-second screen recording (autoplays in feed, massively outperforms screenshots) · one architecture diagram · a real question at the end to drive comments.

---

## 10. Pre-build advice (read before writing a line of code)

### 10.1 The things that decide whether this ever gets finished

**Set a hard ship date and let quality bend, not scope.** The overwhelming reason portfolio projects die is scope creep at 80% completion — the build is nearly done, it isn't polished, so it never gets posted. Put a date on the calendar. Ship on that date even if the empty states are ugly.

**Commit small and often, publicly.** Recruiters do look at the contribution graph and the commit history. Twenty-five meaningful commits over four weeks reads as sustained engineering. One 12,000-line "initial commit" reads as a tutorial you copied. Write real commit messages.

**Write the README before the code.** README-driven development forces you to decide what this actually is. If you can't describe a feature in two sentences, it isn't designed yet. The README is also, realistically, the only artifact 80% of visitors will read.

### 10.2 The things that decide whether it's worth anything as a portfolio piece

**Ship demo accounts. This is the single highest-leverage thing on this list.** A signup wall kills roughly everyone who clicks your link. Put credentials directly in the README and on the login page:
- `demo@scrimmate.app` / `demo1234` — a regular user, pre-joined to a couple of events
- `admin@scrimmate.app` / `admin1234` — so people can actually see the moderation queue, which is the most interesting screen you're building

Seed the admin queue with a few genuinely pending grounds and sports (including one obvious duplicate) so the queue has something to demo instead of showing "No pending items."

**Build mobile-first, at 375px.** This app is used standing outside a court, on a phone, deciding whether to join a game in an hour. Beyond that: recruiters open LinkedIn links on their phones. A desktop-first build that breaks at mobile width undoes the whole post. Design the narrow layout first and let it grow.

**Add a "Decisions & tradeoffs" section to the README.** Five or six short entries — why a modular monolith over microservices, why pessimistic locking over optimistic, why PostGIS over Haversine in application code, why one universal skill scale instead of NTRP/DUPR per sport, why pending sports stay usable by their submitter. This costs thirty minutes and is the highest signal-per-word content in the entire repo. Most candidates cannot articulate *why* they chose anything.

**The 60-second demo video matters more than the code.** Video autoplays in the LinkedIn feed; a GitHub link does not. Record: open app → allow location → see nearby games → join one → submit a ground → switch to admin → approve it with the duplicate warning visible. No narration needed, just captions.

### 10.3 Safety and privacy — not optional, and a maturity signal

The waiver covers injury. It does not cover the fact that you are arranging for strangers to meet in physical locations. Build these, they're small:

- **Report / block user**, and **host can remove a participant** from their event.
- **Don't expose phone numbers or emails** between users at all in v1. If people need to coordinate, that's what the stretch-goal chat is for.
- **Grounds are public places only** — make this an explicit submission rule and an admin rejection reason. No private residences.
- **Location privacy:** store the user's approximate home area (city-level or a coarsened coordinate), never a breadcrumb trail of where they've been. Request browser geolocation *per session* for the feed; don't persist it. Say this plainly in the README — deliberately collecting less data than you could is something experienced engineers notice.
- Rate-limit auth endpoints (bucket4j or a simple filter). Login brute-forcing is the most basic thing to get wrong.

### 10.4 Technical gotchas that will actually bite you

**You need a scheduled job and you will forget it.** Nothing flips an event from `OPEN` to `COMPLETED` on its own. A `@Scheduled` task every 15 minutes should: mark past events `COMPLETED`, cancel events that never hit `min_players` by start time, and (later) fire reminder notifications. Build it in Phase 4, not as an afterthought — status transitions leaking into request handlers is a mess to unwind later.

**`.env.example`, never `.env`.** Cloudinary keys, DB URLs, JWT secrets. A committed secret in a public repo is a bad look that's hard to scrub from git history.

**Soft-delete users, and build account deletion.** `is_active` plus anonymization, so deleting an account doesn't cascade-delete the events other people joined. Also the correct answer if anyone ever asks about GDPR.

**Accessibility basics are cheap here:** real `<button>` elements, labels on inputs, alt text, visible focus rings, 4.5:1 contrast. Twenty minutes of work, and it's a differentiator if anyone checks.

**Check the name isn't taken** before you buy a domain or print it across a repo — a quick trademark and app-store search.

### 10.5 One product reality worth knowing

This category has a brutal cold-start problem: an empty pickup-sports app is worthless, because the product *is* the other people. It doesn't matter for a portfolio project — seed data solves the demo entirely — but knowing it, and writing one honest paragraph in the README about how you'd bootstrap liquidity (launch one neighborhood, one sport, seed with existing WhatsApp groups), turns a coding project into something you can hold a product conversation about in an interview. That paragraph is worth more than another feature.

---

## 11. Immediate next steps

1. Lock the name and grab the GitHub repo.
2. I scaffold the repo: Spring Boot + Postgres/PostGIS via Docker Compose, Flyway migrations for the schema above, React+Vite+Tailwind frontend, CI pipeline — so you start from a running skeleton instead of a blank folder.
3. Build Phase 1.

Say the word and I'll generate the scaffold.
