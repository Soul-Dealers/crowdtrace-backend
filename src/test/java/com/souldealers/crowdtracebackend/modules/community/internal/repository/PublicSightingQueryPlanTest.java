package com.souldealers.crowdtracebackend.modules.community.internal.repository;

import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The public sighting queries read the credible index, never the whole table. */
class PublicSightingQueryPlanTest extends CasePostgresTestSupport {
    private static final String INDEX = "idx_sightings_case_credible";

    @Autowired private CaseRecordRepository cases;
    private long caseId;

    @BeforeEach
    void seed() {
        long reporter = user(UUID.randomUUID() + "@example.com");
        caseId = cases.saveAndFlush(aCase(reporter).reviewStatus(ReviewStatus.APPROVED)
                .caseStatus(CaseStatus.MISSING).approvedAt(at(9)).build()).getId();
        jdbc.update("""
                INSERT INTO sightings (case_id, submitted_by, seen_on, region, area, details, verdict, public_area,
                                       created_at)
                SELECT ?, ?, DATE '2026-01-01' + (n % 300)::int, 'GREATER_ACCRA', 'Area', 'Saw',
                       CASE WHEN n % 3 = 0 THEN 'CREDIBLE' ELSE 'UNCHECKED' END,
                       CASE WHEN n % 3 = 0 THEN 'Place' END, now()
                FROM generate_series(1, 20000) AS s(n)""", caseId, reporter);
        jdbc.execute("ANALYZE sightings");
        jdbc.execute("SET LOCAL enable_seqscan = off");
    }

    @Test
    void theCountsReadTheCredibleIndex() {
        assertUsesIndex(SightingRepository.CREDIBLE_BY_DAY.replace(":caseId", "" + caseId)
                .replace(":first", "DATE '2026-10-01'").replace(":last", "DATE '2026-10-14'"));
    }

    @Test
    void theRecentListReadsTheCredibleIndex() {
        assertUsesIndex(SightingRepository.RECENT_CREDIBLE.replace(":caseId", "" + caseId)
                .replace(":first", "DATE '2026-10-01'").replace(":last", "DATE '2026-10-14'").replace(":limit", "10"));
    }

    private void assertUsesIndex(String sql) {
        String plan = String.join("\n", jdbc.queryForList("EXPLAIN " + sql, String.class));
        assertThat(plan).as("plan\n" + plan).doesNotContain("Seq Scan").contains(INDEX);
    }
}
