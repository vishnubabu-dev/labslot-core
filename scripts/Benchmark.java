import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Standalone H2 benchmark: seeds 100k bookings across 50 rooms, then measures
 * the availability-search query (NOT EXISTS overlap) before vs after creating
 * the composite index (room_id, start_time, end_time) used in production.
 * Run via scripts/benchmark.py (locates the H2 jar from the local Maven repo).
 */
public class Benchmark {
    static final String AVAILABILITY_SQL = """
        SELECT r.id, r.name FROM rooms r
        WHERE r.active = TRUE AND r.capacity >= 4
          AND NOT EXISTS (SELECT b.id FROM bookings b
                          WHERE b.room_id = r.id AND b.status = 'CONFIRMED'
                            AND b.start_time < ? AND b.end_time > ?)
        ORDER BY r.capacity, r.name
        """;

    public static void main(String[] args) throws Exception {
        int totalBookings = args.length > 0 ? Integer.parseInt(args[0]) : 100_000;
        int roomCount = 50;
        try (Connection c = DriverManager.getConnection(
                "jdbc:h2:mem:bench;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE", "sa", "")) {
            try (Statement st = c.createStatement()) {
                st.execute("CREATE TABLE rooms (id BIGINT PRIMARY KEY, name VARCHAR(120), capacity INT, active BOOLEAN)");
                st.execute("CREATE TABLE bookings (id BIGINT PRIMARY KEY, room_id BIGINT, start_time TIMESTAMP, end_time TIMESTAMP, status VARCHAR(20))");
                for (int i = 1; i <= roomCount; i++) {
                    st.execute("INSERT INTO rooms VALUES (%d,'Room-%d',%d,TRUE)".formatted(i, i, 4 + (i % 60)));
                }
            }
            long t0 = System.nanoTime();
            Random rng = new Random(42);
            LocalDateTime base = LocalDateTime.now().plusDays(1).withMinute(0).withSecond(0).withNano(0);
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO bookings VALUES (?,?,?,?,?)")) {
                for (int i = 1; i <= totalBookings; i++) {
                    LocalDateTime s = base.plusHours(rng.nextInt(24 * 90));
                    ps.setLong(1, i);
                    ps.setLong(2, 1 + rng.nextInt(roomCount));
                    ps.setTimestamp(3, Timestamp.valueOf(s));
                    ps.setTimestamp(4, Timestamp.valueOf(s.plusHours(1 + rng.nextInt(3))));
                    ps.setString(5, rng.nextInt(10) == 0 ? "CANCELLED" : "CONFIRMED");
                    ps.addBatch();
                    if (i % 5000 == 0) ps.executeBatch();
                }
                ps.executeBatch();
            }
            double seedSec = (System.nanoTime() - t0) / 1e9;
            System.out.printf("seeded_bookings=%d rooms=%d seed_seconds=%.2f%n", totalBookings, roomCount, seedSec);

            LocalDateTime qStart = base.plusDays(30).withHour(10);
            LocalDateTime qEnd = qStart.plusHours(2);

            Stats before = measure(c, qStart, qEnd, 200);
            System.out.printf("availability_no_index: runs=%d avg_ms=%.3f p50_ms=%.3f p95_ms=%.3f rows=%d%n",
                    before.runs, before.avg, before.p50, before.p95, before.rows);

            try (Statement st = c.createStatement()) {
                st.execute("CREATE INDEX idx_bookings_room_window ON bookings (room_id, start_time, end_time)");
                st.execute("ANALYZE");
            }
            Stats after = measure(c, qStart, qEnd, 200);
            System.out.printf("availability_with_index: runs=%d avg_ms=%.3f p50_ms=%.3f p95_ms=%.3f rows=%d%n",
                    after.runs, after.avg, after.p50, after.p95, after.rows);
            System.out.printf("speedup_avg=%.2fx speedup_p95=%.2fx%n",
                    before.avg / after.avg, before.p95 / after.p95);

            try (PreparedStatement ps = c.prepareStatement("EXPLAIN " + AVAILABILITY_SQL)) {
                ps.setTimestamp(1, Timestamp.valueOf(qEnd));
                ps.setTimestamp(2, Timestamp.valueOf(qStart));
                ResultSet rs = ps.executeQuery();
                System.out.println("explain_with_index:");
                while (rs.next()) System.out.println("  " + rs.getString(1).replace("\n", "\n  "));
            }
        }
    }

    record Stats(int runs, double avg, double p50, double p95, int rows) {}

    static Stats measure(Connection c, LocalDateTime qStart, LocalDateTime qEnd, int runs) throws Exception {
        // warmup
        for (int i = 0; i < 20; i++) runOnce(c, qStart, qEnd);
        List<Double> times = new ArrayList<>();
        int rows = 0;
        for (int i = 0; i < runs; i++) {
            long t0 = System.nanoTime();
            rows = runOnce(c, qStart, qEnd);
            times.add((System.nanoTime() - t0) / 1e6);
        }
        Collections.sort(times);
        double avg = times.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        return new Stats(runs, avg, times.get(runs / 2), times.get((int) (runs * 0.95)), rows);
    }

    static int runOnce(Connection c, LocalDateTime qStart, LocalDateTime qEnd) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(AVAILABILITY_SQL)) {
            ps.setTimestamp(1, Timestamp.valueOf(qEnd));
            ps.setTimestamp(2, Timestamp.valueOf(qStart));
            ResultSet rs = ps.executeQuery();
            int n = 0;
            while (rs.next()) n++;
            return n;
        }
    }
}
