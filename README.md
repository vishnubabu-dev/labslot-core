# LabSlot Core

Conflict-free campus lab & study-room booking. Students/faculty book rooms for
time slots; the system guarantees **no two confirmed bookings ever overlap**
for the same room — even under concurrent requests — and automatically
promotes the waitlist when a slot frees up.

Built by **Vishnu Babu** (SRM KTR, CSE '29). Java 21 · Spring Boot 3 ·
PostgreSQL (Supabase) · vanilla HTML/CSS/JS frontend. 100% free-tier hosting.

## Problem

Lab/study-room booking on campus runs on paper registers and WhatsApp groups:
double-bookings, no waitlist fairness, no audit trail. LabSlot replaces that
with role-based booking, atomic conflict detection, FIFO waitlist promotion,
availability search, and an audit log of every action.

## Architecture

```mermaid
flowchart LR
    UI[Static frontend<br/>HTML/CSS/JS] -->|REST + JWT| API[Spring Boot API]
    subgraph API layers
        C[Controllers] --> S[Services<br/>transactions + rules]
        S --> R[Repositories<br/>Spring Data JPA]
    end
    R --> DB[(PostgreSQL / Supabase<br/>Flyway schema + indexes)]
    S -.->|SELECT FOR UPDATE<br/>per-room lock| DB
```

- **Controller** — HTTP, bean validation, error mapping (409 conflict, 403 role, 401 auth).
- **Service** — booking/waitlist/auth business rules, transaction boundaries.
- **Repository** — overlap & availability queries shaped for the composite index.
- **Security** — stateless JWT filter, BCrypt passwords, role gates in the filter chain.

### Concurrency: how double-booking is prevented

Check-then-insert is racy: two requests can both see "free" and both insert.
LabSlot takes a **pessimistic row lock on the Room row**
(`SELECT ... FOR UPDATE`) inside the booking transaction. All booking,
cancellation, and waitlist-promotion attempts for the same room serialize on
that lock, making overlap-check + insert atomic per room; different rooms
proceed in parallel. Verified by a race test with 16 concurrent threads: exactly one `201`,
fifteen `409`s.

Tradeoff: a Postgres exclusion constraint
(`EXCLUDE USING gist (room_id WITH =, tstzrange(start_time,end_time) WITH &&)`)
is stronger still, but Postgres-only — it would break the H2 test/demo
profile. Row locking is portable and ample at campus scale; the exclusion
constraint is the documented production hardening step.

Overlap uses half-open intervals (`existing.start < new.end AND
existing.end > new.start`), so back-to-back bookings are allowed.

### Database

Flyway migration `V1__init.sql` owns the schema (`ddl-auto: validate`):
users, rooms, bookings, waitlist_entries, audit_logs; unique constraints on
email and room name; composite index
`idx_bookings_room_window (room_id, start_time, end_time)` for the
overlap/availability hot path, plus supporting indexes for user bookings,
waitlist FIFO, and room filtering.

## API

| Method | Path | Auth | Description |
|---|---|---|---|
| POST | `/api/auth/register` | public | Register (STUDENT/FACULTY only; ADMIN cannot self-register) |
| POST | `/api/auth/login` | public | Login → JWT |
| GET | `/api/auth/me` | any | Current user |
| GET | `/api/health` | public | Health check |
| GET | `/api/rooms` | public | List active rooms |
| GET | `/api/rooms/availability?start=&end=&minCapacity=&type=&building=` | public | Rooms free for the window |
| POST | `/api/rooms` | ADMIN | Create room |
| DELETE | `/api/rooms/{id}` | ADMIN | Deactivate room |
| POST | `/api/bookings` | any | Book slot (409 on overlap) |
| GET | `/api/bookings/me` | any | My bookings |
| GET | `/api/bookings` | ADMIN | All bookings |
| DELETE | `/api/bookings/{id}` | owner/ADMIN | Cancel → waitlist auto-promotion |
| POST | `/api/waitlist` | any | Join waitlist for a taken slot |
| GET | `/api/waitlist/me` | any | My waitlist entries |
| DELETE | `/api/waitlist/{id}` | owner/ADMIN | Leave waitlist |
| GET | `/api/audit` | ADMIN | Audit log (latest 200) |

Times are ISO local date-times, e.g. `2027-01-15T10:00:00`. Max booking
duration 8 hours; start cannot be in the past.

## Run locally (zero setup, H2 + demo data)

Requires JDK 21.

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
# open http://localhost:8080
```

Demo accounts (seeded only in the `local` profile / `SEED_DEMO=true`;
public demo credentials, never enable in production):

| Role | Email | Password |
|---|---|---|
| ADMIN | admin@labslot.demo | admin-demo-pass |
| FACULTY | faculty@labslot.demo | faculty-demo-pass |
| STUDENT | student@labslot.demo | student-demo-pass |

```bash
# smoke test
curl -s localhost:8080/api/health
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"student@labslot.demo","password":"student-demo-pass"}' | python3 -c 'import sys,json;print(json.load(sys.stdin)["token"])')
curl -s localhost:8080/api/rooms
```

## Tests

```bash
./mvnw test
```

Integration tests (H2, Flyway schema): register/login/duplicate/wrong-password,
ADMIN self-register block, role gates, booking conflict 409, adjacent-slot
allowance, waitlist promotion on cancel, availability exclusion, and a
concurrent-booking race with 16 concurrent threads (exactly one winner).

## Benchmarks

```bash
./mvnw test-compile   # ensures H2 jar is in local Maven repo
python3 scripts/benchmark.py            # DB benchmark + HTTP race if app is up
```

Measured (2026-12-23, H2, 100k bookings / 50 rooms, 200 runs):
availability search avg **0.061 ms → 0.017 ms** and p95 **0.108 ms → 0.029 ms**
after adding the composite index (**3.5× avg / 3.7× p95 speedup**, plan
verified via `EXPLAIN`). HTTP race: 32 concurrent bookings for one slot →
**1× 201, 31× 409, 0 errors, 0.36 s wall**.

Full methodology and raw output: [docs/BENCHMARKS.md](docs/BENCHMARKS.md).

## Configuration (environment variables)

| Variable | Purpose |
|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL, e.g. `jdbc:postgresql://<host>:5432/<db>?sslmode=require` |
| `SPRING_DATASOURCE_USERNAME` | DB user |
| `SPRING_DATASOURCE_PASSWORD` | DB password |
| `JWT_SECRET` | JWT signing secret, ≥32 chars (boot fails without it) |
| `JWT_EXPIRY_MINUTES` | Token lifetime (default 720) |
| `SEED_DEMO` | `true` seeds demo data — local only, never production |
| `PORT` | HTTP port (default 8080; Render injects this) |

See `.env.example`. Never commit real values.

## Deployment (free tier)

1. **Supabase** — create a free project; copy the Postgres connection details
   (use the pooler host if direct IPv6 is unavailable). Build the JDBC URL:
   `jdbc:postgresql://<host>:5432/postgres?sslmode=require`.
2. **Render** — New Web Service from this repo (Docker runtime; `render.yaml`
   blueprint included, health check `/api/health`). Set
   `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` in the dashboard; `JWT_SECRET`
   is auto-generated by the blueprint. Free tier spins down when idle —
   first request after idle is slow (cold start).
3. **Vercel (optional)** — the frontend is served by Spring Boot itself, so a
   single Render deploy is enough. `vercel.json` is included if you prefer
   hosting the static frontend on Vercel with `/api/*` rewritten to Render;
   update the Render hostname in it first.
4. Flyway migrates the schema automatically on first boot.

## Tradeoffs

- Row locks vs exclusion constraint (above): portability over maximal strength.
- Stateless JWT: no server sessions, but no instant token revocation; short
  expiry is the mitigation. Refresh tokens are roadmap.
- Vanilla JS frontend: zero build step, single deploy; less rich than React.
- Free-tier single instance: cold starts, no horizontal scaling; the design
  (DB locks, stateless auth) scales horizontally when needed.

## Roadmap

- Postgres exclusion constraint as a second line of defense
- Refresh tokens + email verification
- Email/push notification on waitlist promotion
- Recurring bookings, room photos/amenities, calendar (.ics) export
- Admin analytics: utilization heatmap per room/building

## License

MIT © Vishnu Babu
