package com.souldealers.crowdtracebackend.modules.casefile.internal.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Home page reads and the daily rotation. Every case query matches a V35 partial index. */
@Repository
@RequiredArgsConstructor
public class HomeCaseQueries {
    private static final String OPEN = "c.review_status = 'APPROVED' AND c.case_status = 'MISSING'";
    private static final String SAFE = "c.review_status = 'APPROVED' AND c.case_status = 'FOUND_SAFE'";
    public static final String RECENTLY_MISSING = "SELECT c.id FROM cases c WHERE " + OPEN
            + " ORDER BY c.last_seen_date DESC, c.approved_at DESC, c.id DESC LIMIT ?";
    public static final String RECENTLY_FOUND_SAFE = "SELECT c.id FROM cases c WHERE " + SAFE
            + " ORDER BY c.resolved_at DESC, c.id DESC LIMIT ?";
    public static final String OPEN_COUNT = "SELECT count(*) FROM cases c WHERE " + OPEN;
    public static final String FOUND_SAFE_COUNT = "SELECT count(*) FROM cases c WHERE " + SAFE;
    /** Longest since their last rotation first (never rotated first), then oldest approval, then id. */
    public static final String ROTATION_CANDIDATES = "SELECT c.id FROM cases c WHERE " + OPEN
            + " ORDER BY (SELECT max(r.rotation_date) FROM home_rotations r WHERE r.case_id = c.id) ASC NULLS FIRST,"
            + " c.approved_at ASC, c.id ASC LIMIT ?";

    private final JdbcTemplate jdbc;

    public List<Long> recentlyMissing(int limit) {
        return jdbc.queryForList(RECENTLY_MISSING, Long.class, limit);
    }

    public List<Long> recentlyFoundSafe(int limit) {
        return jdbc.queryForList(RECENTLY_FOUND_SAFE, Long.class, limit);
    }

    public long openCount() {
        return jdbc.queryForObject(OPEN_COUNT, Long.class);
    }

    public long foundSafeCount() {
        return jdbc.queryForObject(FOUND_SAFE_COUNT, Long.class);
    }

    public List<Long> rotationCandidates(int limit) {
        return jdbc.queryForList(ROTATION_CANDIDATES, Long.class, limit);
    }

    public boolean rotationPicked(LocalDate day) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM home_rotation_days WHERE rotation_date = ?)", Boolean.class,
                Date.valueOf(day)));
    }

    /**
     * Claims the day; true for exactly one caller. A concurrent claimer waits on the primary key until the winner
     * commits, then gets false and reads the winner's set.
     */
    public boolean claimRotation(LocalDate day, LocalDateTime now) {
        return jdbc.update("INSERT INTO home_rotation_days (rotation_date, picked_at) VALUES (?, ?) "
                + "ON CONFLICT DO NOTHING", Date.valueOf(day), Timestamp.valueOf(now)) == 1;
    }

    public void storeRotation(LocalDate day, List<Long> caseIds) {
        for (int i = 0; i < caseIds.size(); i++) {
            jdbc.update("INSERT INTO home_rotations (rotation_date, case_id, position) VALUES (?, ?, ?)",
                    Date.valueOf(day), caseIds.get(i), i);
        }
    }

    public List<Long> rotation(LocalDate day) {
        return jdbc.queryForList("SELECT case_id FROM home_rotations WHERE rotation_date = ? ORDER BY position",
                Long.class, Date.valueOf(day));
    }
}
