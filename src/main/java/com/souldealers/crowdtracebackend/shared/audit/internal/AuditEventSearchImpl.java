package com.souldealers.crowdtracebackend.shared.audit.internal;

import com.souldealers.crowdtracebackend.shared.CursorResponse;
import com.souldealers.crowdtracebackend.shared.SeekCursor;
import com.souldealers.crowdtracebackend.shared.audit.AuditActorRole;
import com.souldealers.crowdtracebackend.shared.audit.AuditEventSearch;
import com.souldealers.crowdtracebackend.shared.audit.AuditEventSearchQuery;
import com.souldealers.crowdtracebackend.shared.audit.AuditEventView;
import com.souldealers.crowdtracebackend.shared.audit.AuditTargetRef;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
class AuditEventSearchImpl implements AuditEventSearch {
    static final int MAX_SIZE = 100;
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> METADATA = new TypeReference<>() {
    };

    private final JdbcClient jdbc;

    AuditEventSearchImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A statement and its named parameters; package-visible so query-plan tests can EXPLAIN it. */
    record Sql(String text, Map<String, Object> params) {
    }

    @Override
    public CursorResponse<AuditEventView> search(AuditEventSearchQuery query, String cursor, int size) {
        int limit = Math.clamp(size, 1, MAX_SIZE);
        SeekCursor seek = cursor == null || cursor.isEmpty() ? null : SeekCursor.decode(cursor);
        Sql sql = sqlFor(query, seek, limit + 1);
        List<AuditEventView> fetched = jdbc.sql(sql.text()).params(sql.params()).query(ROW).list();
        boolean hasNext = fetched.size() > limit;
        List<AuditEventView> page = hasNext ? fetched.subList(0, limit) : fetched;
        String next = hasNext ? new SeekCursor(page.getLast().occurredAt(), page.getLast().id()).encode() : null;
        return new CursorResponse<>(page, limit, hasNext, next);
    }

    static Sql sqlFor(AuditEventSearchQuery query, SeekCursor seek, int fetch) {
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        if (!query.actions().isEmpty()) {
            where.add("a.action IN (:actions)");
            params.put("actions", List.copyOf(query.actions()));
        }
        if (query.actorId() != null) {
            where.add("a.actor_id = :actorId");
            params.put("actorId", query.actorId());
        }
        if (query.systemActor()) {
            where.add("a.actor_id IS NULL");
        }
        if (!query.actorRoles().isEmpty()) {
            where.add("a.actor_role IN (:actorRoles)");
            params.put("actorRoles", query.actorRoles().stream().map(AuditActorRole::name).toList());
        }
        if (query.targetType() != null) {
            where.add("a.target_type = :targetType");
            params.put("targetType", query.targetType());
        }
        if (query.targetId() != null) {
            where.add("a.target_id = :targetId");
            params.put("targetId", query.targetId());
        }
        if (!query.anyOfTargets().isEmpty()) {
            List<String> any = new ArrayList<>();
            for (int i = 0; i < query.anyOfTargets().size(); i++) {
                AuditTargetRef ref = query.anyOfTargets().get(i);
                if (ref.targetIds().isEmpty()) {
                    continue;
                }
                any.add("(a.target_type = :anyType" + i + " AND a.target_id IN (:anyIds" + i + "))");
                params.put("anyType" + i, ref.targetType());
                params.put("anyIds" + i, ref.targetIds());
            }
            where.add(any.isEmpty() ? "FALSE" : "(" + String.join(" OR ", any) + ")");
        }
        if (query.eventId() != null) {
            where.add("a.id = :eventId");
            params.put("eventId", query.eventId());
        }
        if (query.from() != null) {
            where.add("a.occurred_at >= :from");
            params.put("from", Timestamp.valueOf(query.from()));
        }
        if (query.to() != null) {
            where.add("a.occurred_at < :to");
            params.put("to", Timestamp.valueOf(query.to()));
        }
        if (seek != null) {
            where.add("(a.occurred_at, a.id) < (:seekAt, :seekId)");
            params.put("seekAt", Timestamp.valueOf(seek.createdAt()));
            params.put("seekId", seek.id());
        }
        params.put("fetch", fetch);
        String text = """
                SELECT a.id, a.occurred_at, a.actor_id, a.actor_role, a.action, a.target_type, a.target_id,
                       a.metadata::text AS metadata, a.correlation_id,
                       (SELECT min(c.id) FROM audit_events c
                         WHERE c.target_type = 'AUDIT_EVENT' AND c.target_id = a.id) AS corrected_by
                  FROM audit_events a"""
                + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where))
                + " ORDER BY a.occurred_at DESC, a.id DESC LIMIT :fetch";
        return new Sql(text, params);
    }

    private static final RowMapper<AuditEventView> ROW = (rs, row) -> new AuditEventView(
            rs.getLong("id"), rs.getTimestamp("occurred_at").toLocalDateTime(),
            rs.getObject("actor_id", Long.class), AuditActorRole.valueOf(rs.getString("actor_role")),
            rs.getString("action"), rs.getString("target_type"), rs.getLong("target_id"),
            MAPPER.readValue(rs.getString("metadata"), METADATA), rs.getString("correlation_id"),
            rs.getObject("corrected_by", Long.class));
}
