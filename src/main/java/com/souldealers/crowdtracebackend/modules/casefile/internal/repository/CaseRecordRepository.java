package com.souldealers.crowdtracebackend.modules.casefile.internal.repository;

import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseRecord;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CaseRecordRepository extends JpaRepository<CaseRecord, Long>, JpaSpecificationExecutor<CaseRecord> {
    Optional<CaseRecord> findByIdAndReviewStatus(Long id, ReviewStatus reviewStatus);

    List<CaseRecord> findByIdInAndReviewStatus(Collection<Long> ids, ReviewStatus reviewStatus);

    boolean existsByIdAndReviewStatus(Long id, ReviewStatus reviewStatus);

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<CaseRecord> findSharedById(Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<CaseRecord> findSharedByIdAndReviewStatus(Long id, ReviewStatus reviewStatus);

    Optional<CaseRecord> findByIdAndReporterId(Long id, Long reporterId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CaseRecord c WHERE c.id = :id AND c.reporterId = :reporterId")
    Optional<CaseRecord> findOwnedByIdForUpdate(@Param("id") Long id, @Param("reporterId") Long reporterId);

    Page<CaseRecord> findByReporterIdOrderByCreatedAtDescIdDesc(Long reporterId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CaseRecord c WHERE c.id = :id")
    Optional<CaseRecord> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT c.id AS id, c.fullName AS fullName, c.lastSeenDate AS lastSeenDate
            FROM CaseRecord c
            WHERE c.id <> :caseId AND c.lastSeenDate BETWEEN :from AND :to
            ORDER BY c.id
            """)
    List<CaseDuplicateCandidate> findDuplicateCandidates(
            @Param("caseId") Long caseId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** The CT-032 retention windows; cutoffs come from {@code RetentionCutoffs}. */
    String RETENTION_ELIGIBLE = """
            c.sensitive_data_deleted_at IS NULL AND (
                (c.review_status = 'APPROVED' AND c.resolved_at <= :resolvedBefore)
                OR (c.review_status = 'TAKEN_DOWN' AND c.taken_down_at <= :takenDownBefore)
                OR (c.review_status = 'REJECTED' AND EXISTS (
                    SELECT 1 FROM case_reviews r
                    WHERE r.case_id = c.id AND r.decision = 'REJECTED' AND r.created_at <= :rejectedBefore)))
            """;

    @Query(value = "SELECT c.id FROM cases c WHERE " + RETENTION_ELIGIBLE + " ORDER BY c.id", nativeQuery = true)
    List<Long> findRetentionEligibleIds(@Param("resolvedBefore") LocalDateTime resolvedBefore,
                                        @Param("takenDownBefore") LocalDateTime takenDownBefore,
                                        @Param("rejectedBefore") LocalDateTime rejectedBefore);

    /** One due case for the retention preview; built on the same predicate as the run. */
    interface RetentionDueRow {
        Long getCaseId();
        String getReason();
        LocalDateTime getDueSince();
        Boolean getHasDetails();
        Integer getReportFiles();
    }

    @Query(value = """
            SELECT c.id AS caseId,
                   CASE c.review_status WHEN 'APPROVED' THEN 'RESOLVED' ELSE c.review_status END AS reason,
                   CASE c.review_status
                       WHEN 'APPROVED' THEN c.resolved_at
                       WHEN 'TAKEN_DOWN' THEN c.taken_down_at
                       ELSE (SELECT MAX(r.created_at) FROM case_reviews r
                             WHERE r.case_id = c.id AND r.decision = 'REJECTED') END AS dueSince,
                   EXISTS (SELECT 1 FROM case_sensitive_details d WHERE d.case_id = c.id) AS hasDetails,
                   (SELECT CAST(count(*) AS INTEGER) FROM case_files f
                    WHERE f.case_id = c.id AND f.purpose IN ('REPORT', 'SIGHTING_PHOTO') AND f.deleted_at IS NULL) AS reportFiles
            FROM cases c WHERE\s""" + RETENTION_ELIGIBLE + " ORDER BY c.id", nativeQuery = true)
    List<RetentionDueRow> findRetentionDue(@Param("resolvedBefore") LocalDateTime resolvedBefore,
                                           @Param("takenDownBefore") LocalDateTime takenDownBefore,
                                           @Param("rejectedBefore") LocalDateTime rejectedBefore);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM cases c WHERE c.id = :id AND " + RETENTION_ELIGIBLE + ")",
            nativeQuery = true)
    boolean isRetentionEligible(@Param("id") Long id, @Param("resolvedBefore") LocalDateTime resolvedBefore,
                                @Param("takenDownBefore") LocalDateTime takenDownBefore,
                                @Param("rejectedBefore") LocalDateTime rejectedBefore);
}
