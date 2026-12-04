package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseCursor;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseListItem;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSearchQuery;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSearchService;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSort;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.Gender;
import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.CursorResponse;
import com.souldealers.crowdtracebackend.shared.SortDirection;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
class AdminCaseSearchServiceImpl implements AdminCaseSearchService {
    static final int MAX_SIZE = 100;

    private static final String COLUMNS = """
            id, full_name, age, gender, region, review_status, case_status, priority_minor, duplicate_flag,
            submitted_at, approved_at, resolved_at, closed_at, updated_at, last_seen_date""";

    /** Every file ever attached to a case, deleted ones included; package-visible for the query-plan test. */
    static final String FILE_IDS_SQL = "SELECT id FROM case_files WHERE case_id = :caseId ORDER BY id";

    private final JdbcClient jdbc;

    AdminCaseSearchServiceImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A statement and its named parameters; package-visible so query-plan tests can EXPLAIN it. */
    record Sql(String text, Map<String, Object> params) {
    }

    @Override
    @RequiresModerator
    public CursorResponse<AdminCaseListItem> search(AdminCaseSearchQuery query, String cursor, int size) {
        int limit = Math.clamp(size, 1, MAX_SIZE);
        AdminCaseCursor seek = cursor == null || cursor.isEmpty() ? null
                : AdminCaseCursor.decode(cursor, query.sort(), query.direction());
        Sql sql = sqlFor(query, seek, limit + 1);
        List<AdminCaseListItem> fetched = jdbc.sql(sql.text()).params(sql.params()).query(ROW).list();
        boolean hasNext = fetched.size() > limit;
        List<AdminCaseListItem> page = hasNext ? fetched.subList(0, limit) : fetched;
        String next = hasNext ? cursorAfter(query, page.getLast()).encode() : null;
        return new CursorResponse<>(page, limit, hasNext, next);
    }

    @Override
    @RequiresModerator
    public List<Long> fileIdsOf(long caseId) {
        return jdbc.sql(FILE_IDS_SQL).param("caseId", caseId).query(Long.class).list();
    }

    static Sql sqlFor(AdminCaseSearchQuery query, AdminCaseCursor seek, int fetch) {
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        AdminCaseSort sort = query.sort();
        String column = sort.column();
        String direction = query.direction() == SortDirection.DESC ? "DESC" : "ASC";

        if (sort.nullable()) {
            where.add(column + " IS NOT NULL");
        }
        in(where, params, "review_status", "reviewStatuses", names(query.reviewStatuses()));
        in(where, params, "case_status", "caseStatuses", names(query.caseStatuses()));
        in(where, params, "region", "regions", names(query.regions()));
        in(where, params, "gender", "genders", names(query.genders()));
        equal(where, params, "priority_minor", "priorityMinor", query.priorityMinor());
        equal(where, params, "duplicate_flag", "duplicateFlag", query.duplicateFlag());
        equal(where, params, "reporter_id", "reporterId", query.reporterId());
        bound(where, params, "age", ">=", "ageMin", query.ageMin());
        bound(where, params, "age", "<=", "ageMax", query.ageMax());
        range(where, params, "submitted_at", "submitted", query.submittedFrom(), query.submittedTo());
        range(where, params, "approved_at", "published", query.publishedFrom(), query.publishedTo());
        range(where, params, "resolved_at", "resolved", query.resolvedFrom(), query.resolvedTo());
        range(where, params, "closed_at", "closed", query.closedFrom(), query.closedTo());
        range(where, params, "updated_at", "updated", query.updatedFrom(), query.updatedTo());
        bound(where, params, "last_seen_date", ">=", "lastSeenFrom", query.lastSeenFrom());
        bound(where, params, "last_seen_date", "<=", "lastSeenTo", query.lastSeenTo());
        if (query.qIsCaseId()) {
            where.add("id = :caseId");
            params.put("caseId", Long.parseLong(query.q()));
        } else if (query.q() != null) {
            where.add("lower(full_name) LIKE :name ESCAPE '\\'");
            params.put("name", "%" + escapeLike(query.q().toLowerCase(java.util.Locale.ROOT)) + "%");
        }
        if (seek != null) {
            where.add("(" + column + ", id) " + (query.direction() == SortDirection.DESC ? "<" : ">")
                    + " (:seekValue, :seekId)");
            params.put("seekValue", sort.dateValued() ? Date.valueOf(seek.date()) : Timestamp.valueOf(seek.timestamp()));
            params.put("seekId", seek.id());
        }
        params.put("fetch", fetch);
        String text = "SELECT " + COLUMNS + " FROM cases"
                + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where))
                + " ORDER BY " + column + " " + direction + ", id " + direction + " LIMIT :fetch";
        return new Sql(text, params);
    }

    private static AdminCaseCursor cursorAfter(AdminCaseSearchQuery query, AdminCaseListItem last) {
        AdminCaseSort sort = query.sort();
        LocalDateTime timestamp = switch (sort) {
            case SUBMITTED -> last.submittedAt();
            case PUBLISHED -> last.approvedAt();
            case RESOLVED -> last.resolvedAt();
            case CLOSED -> last.closedAt();
            case UPDATED -> last.updatedAt();
            case LAST_SEEN -> null;
        };
        LocalDate date = sort.dateValued() ? last.lastSeenDate() : null;
        return new AdminCaseCursor(sort, query.direction(), timestamp, date, last.id());
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static List<String> names(Collection<? extends Enum<?>> values) {
        return values.stream().map(Enum::name).toList();
    }

    private static void in(List<String> where, Map<String, Object> params, String column, String name,
                           List<String> values) {
        if (!values.isEmpty()) {
            where.add(column + " IN (:" + name + ")");
            params.put(name, values);
        }
    }

    private static void equal(List<String> where, Map<String, Object> params, String column, String name,
                              Object value) {
        if (value != null) {
            where.add(column + " = :" + name);
            params.put(name, value);
        }
    }

    private static void bound(List<String> where, Map<String, Object> params, String column, String operator,
                              String name, Object value) {
        if (value != null) {
            where.add(column + " " + operator + " :" + name);
            params.put(name, value instanceof LocalDate date ? Date.valueOf(date) : value);
        }
    }

    private static void range(List<String> where, Map<String, Object> params, String column, String name,
                              LocalDateTime from, LocalDateTime to) {
        if (from != null) {
            where.add(column + " >= :" + name + "From");
            params.put(name + "From", Timestamp.valueOf(from));
        }
        if (to != null) {
            where.add(column + " < :" + name + "To");
            params.put(name + "To", Timestamp.valueOf(to));
        }
    }

    private static final RowMapper<AdminCaseListItem> ROW = (ResultSet rs, int row) -> new AdminCaseListItem(
            rs.getLong("id"), rs.getString("full_name"), rs.getInt("age"), Gender.valueOf(rs.getString("gender")),
            GhanaRegion.valueOf(rs.getString("region")), ReviewStatus.valueOf(rs.getString("review_status")),
            rs.getString("case_status") == null ? null : CaseStatus.valueOf(rs.getString("case_status")),
            rs.getBoolean("priority_minor"), rs.getBoolean("duplicate_flag"), time(rs, "submitted_at"),
            time(rs, "approved_at"), time(rs, "resolved_at"), time(rs, "closed_at"), time(rs, "updated_at"),
            rs.getDate("last_seen_date").toLocalDate());

    private static LocalDateTime time(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toLocalDateTime();
    }
}
