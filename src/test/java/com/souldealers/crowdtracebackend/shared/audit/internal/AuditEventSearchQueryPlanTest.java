package com.souldealers.crowdtracebackend.shared.audit.internal;

import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.shared.audit.AuditActorRole;
import com.souldealers.crowdtracebackend.shared.audit.AuditEventSearchQuery;
import com.souldealers.crowdtracebackend.shared.audit.AuditTargetRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Audit search must page through indexes, never read the whole log, at a realistic size. */
class AuditEventSearchQueryPlanTest extends CasePostgresTestSupport {
    @Autowired JdbcClient client;

    private long actor;

    @BeforeEach
    void seed() {
        actor = user("plan-actor@example.com");
        jdbc.update("""
                INSERT INTO audit_events (actor_id, actor_role, action, target_type, target_id, metadata, occurred_at)
                SELECT CASE WHEN g % 10 = 0 THEN NULL ELSE ? END,
                    CASE WHEN g % 10 = 0 THEN 'SYSTEM' WHEN g % 10 < 4 THEN 'SUPER_ADMIN' ELSE 'MODERATOR' END,
                    (ARRAY['CASE.APPROVED','CASE.REJECTED','CASE.SENSITIVE_DETAILS_VIEWED',
                           'CASE_FILE.PRIVATE_ACCESS_GRANTED','USER.ROLE_CHANGED'])[1 + g % 5],
                    (ARRAY['CASE','CASE','CASE','CASE_FILE','USER'])[1 + g % 5],
                    g % 5000, '{}'::jsonb, timestamp '2025-01-01' + g * interval '5 minutes'
                FROM generate_series(1, 50000) g
                """, actor);
        jdbc.execute("ANALYZE audit_events");
    }

    @Test
    void defaultSearchUsesAnIndex() {
        assertIndexed(query(null, null, false, null, null, null, null));
    }

    @Test
    void actionSearchUsesAnIndex() {
        assertIndexed(query(Set.of("CASE.REJECTED"), null, false, null, null, null, null));
    }

    @Test
    void actorSearchesUseAnIndex() {
        assertIndexed(query(null, actor, false, null, null, null, null));
        assertIndexed(query(null, null, true, null, null, null, null));
        assertIndexed(query(null, null, false, Set.of(AuditActorRole.SYSTEM), null, null, null));
    }

    @Test
    void targetSearchesUseAnIndex() {
        assertIndexed(query(null, null, false, null, "USER", null, null));
        assertIndexed(query(null, null, false, null, "CASE", 42L, null));
        assertIndexed(query(null, null, false, null, null, null, List.of(new AuditTargetRef("CASE", List.of(42L)),
                new AuditTargetRef("CASE_FILE", List.of(43L, 4043L)))));
    }

    private static AuditEventSearchQuery query(Set<String> actions, Long actorId, boolean system,
                                               Set<AuditActorRole> roles, String targetType, Long targetId,
                                               List<AuditTargetRef> any) {
        return new AuditEventSearchQuery(actions, actorId, system, roles, targetType, targetId, any, null, null, null);
    }

    private void assertIndexed(AuditEventSearchQuery query) {
        AuditEventSearchImpl.Sql sql = AuditEventSearchImpl.sqlFor(query, null, 51);
        String plan = client.sql("EXPLAIN (FORMAT JSON) " + sql.text()).params(sql.params()).query(String.class)
                .single();
        assertThat(plan).as("%s%n%s", query, plan).doesNotContain("Seq Scan");
    }
}
