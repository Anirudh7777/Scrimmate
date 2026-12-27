# ScrimMate

**Find people to play with, discover verified grounds near you, and join pickup games at your skill level.**

Badminton · Cricket · Football · Basketball · Tennis · Pickleball — and whatever the community adds next.

[![CI](https://github.com/Anirudh7777/Scrimmate/actions/workflows/ci.yml/badge.svg)](https://github.com/Anirudh7777/Scrimmate/actions/workflows/ci.yml)

<!-- Add once deployed:
🔗 **[Live demo](https://scrimmate.vercel.app)** · 📖 **[API docs](https://scrimmate-api.onrender.com/swagger-ui.html)**
-->

---

## Try it without signing up

| Role | Email | Password |
|---|---|---|
| Player | `demo@scrimmate.app` | `demo1234` |
| **Admin** | `admin@scrimmate.app` | `admin1234` |

Use the admin account — the **moderation queue** is the most interesting screen in the app. It ships pre-loaded with four submissions that each exercise a different reviewer action: a clean approval (Volleyball), a fuzzy text duplicate to merge ("Foot Ball", scored 58% against Football by `pg_trgm`), junk to reject (Competitive Napping), and a ground placed 35m from an approved one so the **spatial** duplicate warning fires too.

The app also seeds **12 real Bay Area venues and 20 games** across all six sports over the next two weeks — including one deliberately full, so you can see the waitlist path without setting it up yourself.

---

## Why this exists

I moved to a new city and it took three weeks to find people to play football with. Group chats go stale, public courts have no schedule, and nobody knows which grounds are actually any good.

ScrimMate is the smallest thing that fixes that: community-scouted grounds, moderated so the list stays trustworthy, and games you can find by distance, sport, and format.

---

## The interesting problems

This is not a CRUD app in a costume. Four things here needed actual thought.

### 1. Two kinds of duplicate detection, two Postgres extensions

**Spatial** — someone submits "Central Park Court 3" when an approved ground sits 40m away. A `GEOGRAPHY(POINT)` column with a GiST index makes the check a single `ST_DWithin(location, :point, 75)`, returning metres on a sphere with no projection maths.

**Textual** — someone submits "Foot Ball" when Football already exists. `pg_trgm` trigram similarity scores that pair at **0.583**, comfortably over the 0.4 threshold, while genuinely different sports fall well below it.

Neither needs Elasticsearch or a similarity library. Both are one-line migrations.

### 2. A user-extensible taxonomy that doesn't rot

Letting users add sports is the easy half. Keeping the catalog clean six months later — once people have submitted "Foot Ball", "soccer", "FOOTBALL" and "footy" — is the real problem. Three layers run in order on every submission:

1. **Slug normalisation** — `"  Fóot Ball "` → `foot-ball`, caught by exact lookup.
2. **Alias table** — `soccer` resolves silently to Football. The user sees no error; it simply works.
3. **`pg_trgm` similarity** — near-misses the first two can't catch get flagged for a moderator *with a score*.

And when all three miss, the admin has a fourth action most implementations forget: **merge**. It repoints every event and user preference onto the canonical sport, writes a new alias so the same mistake self-corrects next time, and keeps the old row marked `MERGED` with a pointer so existing links still resolve.

### 3. Capacity is a race condition

Two people tap "Join" on the last slot of a 10-person game at the same instant. The naive `SELECT count(*) → if < capacity → INSERT` puts 11 people on a 10-person pitch. Defence in depth:

- **Application** — `SELECT … FOR UPDATE` on the event row inside the join transaction.
- **ORM** — a `@Version` column as an optimistic backstop.
- **Database** — `UNIQUE (event_id, user_id) WHERE status IN ('JOINED','WAITLISTED')`, which makes a double-join impossible even if the service layer is wrong.

**Verified, not asserted.** `EventJoinConcurrencyTest` fires 50 simultaneous joins at a 10-person game behind a `CountDownLatch` and asserts exactly 10 confirmed, 40 waitlisted in a clean 1..40 sequence. The same scenario run directly against Postgres:

```
        With SELECT ... FOR UPDATE:  10 JOINED, 41 WAITLISTED  ✅ exactly at capacity
   Naive app-layer read-then-write:  30 JOINED                 ❌ overfilled by 20
```

Leaving promotes the next person off the waitlist in the same transaction and renumbers the queue, so a freed slot never sits empty while people are queued for it.

### 4. The waiver is versioned

Storing "user accepted the waiver" as a boolean is the common mistake: the moment the text changes you no longer know who agreed to what. We store the **version number**, timestamp, and source IP — so publishing a new waiver re-prompts everyone automatically, with no migration and no manual reset.

---

## Stack

| Layer | Choice | Why |
|---|---|---|
| Backend | Java 21, Spring Boot 3.3 | — |
| Database | PostgreSQL 16 + **PostGIS** + **pg_trgm** | Geo radius search and fuzzy text dedup, natively |
| Migrations | Flyway | Hibernate is `ddl-auto: validate`; Flyway owns the schema |
| Auth | Spring Security, JWT + rotating refresh tokens | Replay of a revoked token revokes the whole family |
| Frontend | React 18, TypeScript, Vite, Tailwind | Vite over CRA — CRA is deprecated |
| Data fetching | TanStack Query | — |
| Forms | React Hook Form + Zod | One schema for validation and types |
| Maps | Leaflet + OpenStreetMap | Free, no API key, no billing surprise mid-demo |
| API docs | springdoc-openapi | Live Swagger UI on the deployed URL |
| Testing | JUnit 5, Testcontainers | Integration tests against real Postgres + PostGIS |

---

## Running locally

```bash
git clone https://github.com/YOURNAME/scrimmate.git
cd scrimmate
cp .env.example .env

# Everything, including the database:
docker compose up --build
```

Frontend → http://localhost:5173 · API → http://localhost:8080 · Swagger → http://localhost:8080/swagger-ui.html

<details>
<summary>Running the pieces separately</summary>

```bash
# Database only
docker compose up db

# Backend
cd backend && mvn spring-boot:run

# Frontend
cd frontend && npm install && npm run dev
```
</details>

---

## What works

Everything below is built and usable end to end:

- **Accounts** — register with an explicit waiver acceptance, sign in, rotating refresh tokens
- **Sports** — six seeded with formats and aliases; anyone can propose a new one, which resolves silently if it's a known variant
- **Grounds** — submit with a draggable map pin, PostGIS duplicate check, moderator approval, browse by distance on a list or map
- **Events** — host a game with sport → format → capacity auto-fill, browse a location feed with sport/format/skill filters, join, take a waitlist place when full, leave (which promotes the next person automatically), host edit/cancel/remove-player
- **My games** — what you're hosting, what you've joined, past games
- **Admin** — two moderation queues (sports and grounds), each with computed duplicate warnings, plus the merge action
- **Scheduled job** — completes finished games, auto-cancels ones that never hit their minimum player count

- **Account verification** — email confirmation gates joining and hosting (not browsing); Google sign-in when a client ID is configured
- **Reliability score** — hosts record who turned up, and that record decides waitlist priority

Still open: in-app chat, push notifications, photo upload for grounds, and sport-specific rating scales. See [PROJECT_PLAN.md](PROJECT_PLAN.md).

---

## Trust: verification and the reliability score

Two separate problems, deliberately solved separately.

**Verification proves an address is reachable.** Email confirmation stops typos and casual throwaways; a disposable-inbox service defeats it in seconds. It's hygiene, not identity, and it's treated as such — it gates joining and hosting, never browsing, because someone arriving from a link should be able to look around before being asked for anything. Google sign-in skips it entirely, since Google already proved the address.

With no SMTP configured the app prints verification links to the console rather than failing. That matters: a clone where nobody can sign up looks broken, and requiring mail credentials to evaluate the project is a bad trade.

**The reliability score is what actually changes behaviour.** A verified account with a visible track record is one people don't want to burn.

```
score = (attended + 4 × 0.80) / (commitments + 4)
```

A Bayesian estimate, not a percentage — and the difference is the whole point. Raw `attended/committed` is badly behaved at low sample sizes:

| Record | Raw % | This model |
|---|---|---|
| Brand new | — | **80** |
| 1 of 1 | 100% | **84** |
| 47 of 50 | 94% | **93** |
| 0 of 1 (one no-show) | 0% | **64** |
| 20 attended, 1 no-show | 95% | **93** |

A raw percentage ranks the 1-for-1 player *above* the 47-of-50 veteran, which is both wrong and, in a system that decides who gets a game, unfair. It also puts a new account with one no-show at zero — effectively unrecoverable. Here that's 64, back above 80 after four games.

**Only no-shows and late cancellations count against you.** Cancelling more than 12 hours out is free, deliberately: the point of a waitlist is that a freed slot gets refilled, and penalising all cancellation teaches people to stay silently signed up for games they know they'll miss. Punish wasting a slot, not releasing one.

**Nobody is penalised by silence.** If a host never records attendance, everyone is excused after 48 hours. A forgetful or vindictive host must not be able to damage scores by omission.

### Waitlist priority, and why it ages

Hosts choose per event: `RELIABILITY` or `FIRST_COME`. Ranking a beginners' session by reliability would put newcomers behind regulars, which is exactly backwards.

On a RELIABILITY event, ordering by score alone has an obvious failure mode — a middling player sits behind every regular forever and never gets the games that would let them rebuild. That's starvation, and it's solved the way priority schedulers solve it: waiting time accrues priority.

```
effective = reliability + min(hours_waited × 0.5, 25)
```

Verified against Postgres:

```
Bob   64, no-showed, joined 3h earlier   →  65.5
Alice 84, attended,  joined 1h ago       →  84.5   ← promoted
                                                     (FIRST_COME would promote Bob)

After Bob waits 60h:  Bob 89.0  >  Alice 84.5      ← no starvation
```

The cap matters. Without it, waiting long enough would beat any score and the whole thing would quietly collapse back into a queue.

---

## Decisions & tradeoffs

**A modular monolith, not microservices.** At this scale, splitting sports/grounds/events into separate services would add network calls, distributed transactions and deployment complexity to buy nothing. Package boundaries give most of the modularity benefit at none of the cost. The event-stream analytics piece is the one part with a genuine case for separation, and it's deliberately deferred.

**Pessimistic locking for event joins, not optimistic.** Join contention is concentrated on popular games right as they fill, which is exactly when optimistic retries thrash. `FOR UPDATE` serialises joins per event — and only per event, so unrelated games are unaffected.

**PostGIS instead of Haversine in application code.** Computing distance in Java means loading every candidate ground into memory. `ST_DWithin` with a GiST index lets the database eliminate almost everything before returning a row.

**One universal skill scale for v1.** Tennis has NTRP (1.0–7.0), pickleball has DUPR (2.0–8.0), and badminton has its own conventions. Shipping six rating systems is scope this doesn't need; there's a column reserved so it can be added without a rewrite.

**Pending sports stay usable by their submitter.** Blocking someone from creating their volleyball game for three days while moderation catches up would kill early adoption. A pending sport works immediately for the person who proposed it and stays discoverable in the location feed — it just doesn't hit the global filter list until approved.

**Refresh tokens are opaque, not JWTs.** A self-contained JWT can't be revoked before it expires. Refresh tokens are random strings stored as SHA-256 hashes, so a database leak yields nothing usable, and presenting an already-revoked token revokes the entire family as a theft signal.

**Tokens in `localStorage`, for now.** XSS-readable, and the honest alternative (httpOnly same-site cookies) needs a CSRF strategy this project doesn't have yet. Isolated behind one module so the swap touches a single file.

**Seeded sports can't be merged or deleted.** Stops an admin accidentally folding Football into something else and orphaning every game on the platform.

---

## Safety & privacy

A waiver covers injury. It does not cover the fact that this arranges for strangers to meet in physical places.

- **No contact details are exposed between users.** No emails, no phone numbers.
- **Report and block**, plus hosts can remove a participant from their own event.
- **Public venues only** — an explicit submission rule and a standing rejection reason. No private residences.
- **No location history.** We store a coarse home city. The feed asks the browser for your position per session and never persists it. Denying permission falls back to manual city search rather than blocking the app.
- **Rate-limited auth endpoints**, bcrypt at cost 12, and identical error messages whether or not an email is registered.

---

## ⚠️ On the waiver text

The waiver shipped in migration `V5` is **placeholder text for a portfolio project**. A waiver checkbox reduces risk; it does not eliminate it, and enforceability varies significantly by jurisdiction — some will not permit waiving liability for negligence at all. Before this goes in front of real people playing real sports, have an actual lawyer write the waiver and terms. I'm not one.

---

## License

MIT
