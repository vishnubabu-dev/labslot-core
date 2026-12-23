#!/usr/bin/env python3
"""LabSlot benchmark runner.

1) DB benchmark: seeds 100k bookings in H2, measures availability search
   before/after the composite index (scripts/Benchmark.java).
2) HTTP race (optional, if app is running): N users race for the same slot;
   expects exactly one 201 and the rest 409. Set BASE_URL (default
   http://localhost:8080). Skipped with a message if the app is unreachable.

Usage:
  JAVA_HOME=~/workspace/tools/jdk21 python3 scripts/benchmark.py [--bookings 100000] [--racers 32]
"""
import argparse, glob, json, os, subprocess, sys, time, urllib.request, urllib.error
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def java_bin():
    home = os.environ.get("JAVA_HOME")
    return os.path.join(home, "bin", "java") if home else "java"


def find_h2_jar():
    hits = sorted(glob.glob(os.path.expanduser("~/.m2/repository/com/h2database/h2/*/h2-*.jar")))
    if not hits:
        sys.exit("H2 jar not found in ~/.m2 — run ./mvnw test-compile first")
    return hits[-1]


def db_benchmark(bookings):
    jar = find_h2_jar()
    print(f"== DB benchmark (H2, {bookings} bookings) ==")
    subprocess.run([java_bin(), "-cp", jar, os.path.join(ROOT, "scripts", "Benchmark.java"),
                    str(bookings)], check=True)


def http(method, url, body=None, token=None):
    req = urllib.request.Request(url, method=method,
        data=json.dumps(body).encode() if body is not None else None,
        headers={"Content-Type": "application/json",
                 **({"Authorization": f"Bearer {token}"} if token else {})})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or b"{}")


def race(base, racers):
    print(f"== HTTP concurrent booking race ({racers} racers, {base}) ==")
    try:
        code, _ = http("GET", base + "/api/health")
    except Exception as e:
        print(f"skipped: app unreachable ({e})")
        return
    if code != 200:
        print(f"skipped: /api/health returned {code}")
        return
    _, rooms = http("GET", base + "/api/rooms")
    room_id = rooms[0]["id"]
    stamp = int(time.time())
    tokens = []
    for i in range(racers):
        code, d = http("POST", base + "/api/auth/register",
                       {"email": f"bench{stamp}-{i}@test.demo", "password": "password-123",
                        "fullName": "Bench", "role": "STUDENT"})
        assert code == 201, (code, d)
        tokens.append(d["token"])
    start = (datetime.now() + timedelta(days=90)).replace(minute=0, second=0, microsecond=0)
    body = {"roomId": room_id, "startTime": start.isoformat(),
            "endTime": (start + timedelta(hours=1)).isoformat()}
    t0 = time.perf_counter()
    with ThreadPoolExecutor(max_workers=racers) as pool:
        codes = list(pool.map(lambda t: http("POST", base + "/api/bookings", body, t)[0], tokens))
    wall = time.perf_counter() - t0
    print(f"racers={racers} created_201={codes.count(201)} conflict_409={codes.count(409)} "
          f"other={racers - codes.count(201) - codes.count(409)} wall_seconds={wall:.2f}")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--bookings", type=int, default=100_000)
    ap.add_argument("--racers", type=int, default=32)
    args = ap.parse_args()
    db_benchmark(args.bookings)
    race(os.environ.get("BASE_URL", "http://localhost:8080"), args.racers)
