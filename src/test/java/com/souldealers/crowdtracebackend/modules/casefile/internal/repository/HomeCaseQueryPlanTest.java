package com.souldealers.crowdtracebackend.modules.casefile.internal.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Every home page query reads indexes, never a whole table, on the pilot-sized population. */
class HomeCaseQueryPlanTest extends CasePostgresTestSupport {

    record Shape(String name, String sql, String... indexes) {
        @Override
        public String toString() {
            return name;
        }
    }

    @BeforeEach
    void seed() {
        long reporter = user("home-plan-" + System.nanoTime() + "@example.com");
        PublicCaseSeed.insertBulk(jdbc, reporter);
        // A year of daily rotations and a few features, so those tables have realistic statistics too.
        jdbc.update("""
                INSERT INTO home_rotation_days (rotation_date, picked_at)
                SELECT DATE '2025-10-01' + d, TIMESTAMP '2025-10-01' + d * INTERVAL '1 day'
                FROM generate_series(0, 364) AS days(d)""");
        jdbc.update("""
                INSERT INTO home_rotations (rotation_date, case_id, position)
                SELECT DATE '2025-10-01' + (n / 6)::int, ids.id, n % 6
                FROM (SELECT id, row_number() OVER (ORDER BY id) - 1 AS n FROM cases
                      WHERE review_status = 'APPROVED' AND case_status = 'MISSING') ids
                WHERE n < 365 * 6""");
        jdbc.update("""
                INSERT INTO case_features (case_id, featured_by, reason, featured_at, granted_at, expires_at, ended_at)
                SELECT id, ?, 'Appeal', TIMESTAMP '2026-01-01', TIMESTAMP '2026-01-01', TIMESTAMP '2026-01-08',
                       CASE WHEN id % 50 = 0 THEN NULL ELSE TIMESTAMP '2026-01-02' END
                FROM cases WHERE review_status = 'APPROVED' AND case_status = 'MISSING' AND id % 10 = 0""", reporter);
        jdbc.execute("ANALYZE cases");
        jdbc.execute("ANALYZE home_rotations");
        jdbc.execute("ANALYZE case_features");
        jdbc.execute("SET LOCAL enable_seqscan = off");
    }

    static Stream<Shape> homeQueries() {
        return Stream.of(
                new Shape("recently missing", HomeCaseQueries.RECENTLY_MISSING.replace("?", "10"),
                        "idx_cases_home_missing"),
                new Shape("recently found safe", HomeCaseQueries.RECENTLY_FOUND_SAFE.replace("?", "4"),
                        "idx_cases_home_found_safe"),
                new Shape("open count", HomeCaseQueries.OPEN_COUNT, "idx_cases_home_missing"),
                new Shape("found-safe count", HomeCaseQueries.FOUND_SAFE_COUNT, "idx_cases_home_found_safe"),
                new Shape("rotation candidates", HomeCaseQueries.ROTATION_CANDIDATES.replace("?", "16"),
                        "idx_cases_home_missing", "idx_home_rotations_case"),
                new Shape("live features", CaseFeatureRepository.LIVE.replace(":now", "TIMESTAMP '2026-01-03'"),
                        "uq_case_features_open", "pk_cases"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("homeQueries")
    void homeQueriesReadIndexesNotTables(Shape shape) {
        String plan = String.join("\n", jdbc.queryForList("EXPLAIN " + shape.sql(), String.class));
        assertThat(plan).as(shape.name() + " plan\n" + plan).doesNotContain("Seq Scan").contains(shape.indexes());
    }
}
