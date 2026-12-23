# Benchmarks — labslot-core

Measured 2026-12-23 on the build VM (Temurin JDK 21.0.13, H2 in-memory in
PostgreSQL mode). Reproduce with:

```bash
./mvnw test-compile
python3 scripts/benchmark.py            # DB benchmark + HTTP race if app is running
BASE_URL=http://127.0.0.1:18080 python3 scripts/benchmark.py
```

## Availability search: before vs after composite index

Setup: 100,000 bookings seeded across 50 rooms (90-day window, ~10%
cancelled, deterministic seed 42). Query = production availability search
(`NOT EXISTS` overlap, capacity ≥ 4) for a 2-hour window; 20 warmup + 200
timed runs each side. Index added between runs:
`CREATE INDEX idx_bookings_room_window ON bookings (room_id, start_time, end_time)`.

| Metric | No index | With composite index | Speedup |
|---|---|---|---|
| avg | 0.061 ms | 0.017 ms | 3.50× |
| p50 | 0.053 ms | 0.014 ms | — |
| p95 | 0.108 ms | 0.029 ms | 3.67× |

Seed time: 2.25 s for 100k rows. Rows returned: 6 available rooms (identical
both sides — correctness preserved).

`EXPLAIN` confirms the plan switches to
`idx_bookings_room_window: start_time < ? AND end_time > ? AND room_id = r.id`
for the `NOT EXISTS` probe instead of scanning bookings per room.

Honest caveat: H2 in-memory absolute times are tiny and not representative of
networked Postgres; the **relative** before/after and the query-plan change
are the signal. On Supabase the same index prevents a sequential scan over
the bookings table as it grows.

## Concurrent booking race (HTTP, live app)

32 registered users race to book the same room + slot simultaneously
against the running app (H2 local profile):

```
racers=32 created_201=1 conflict_409=31 other=0 wall_seconds=0.36
```

Exactly one winner, zero double-bookings, zero 5xx. The same invariant is
covered hermetically in CI by `ConcurrentBookingTest` (16 threads,
service layer).

## Raw output

```
seeded_bookings=100000 rooms=50 seed_seconds=2.25
availability_no_index: runs=200 avg_ms=0.061 p50_ms=0.053 p95_ms=0.108 rows=6
availability_with_index: runs=200 avg_ms=0.017 p50_ms=0.014 p95_ms=0.029 rows=6
speedup_avg=3.50x speedup_p95=3.67x
racers=32 created_201=1 conflict_409=31 other=0 wall_seconds=0.36
```
