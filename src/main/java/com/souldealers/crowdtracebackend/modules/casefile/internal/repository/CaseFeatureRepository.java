package com.souldealers.crowdtracebackend.modules.casefile.internal.repository;

import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFeature;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CaseFeatureRepository extends JpaRepository<CaseFeature, Long> {
    Optional<CaseFeature> findByCaseIdAndEndedAtIsNull(Long caseId);

    /** Ends the case's open grant, if any; for status changes and takedowns, so a reopen never restores it. */
    @Modifying
    @Query("UPDATE CaseFeature f SET f.endedAt = :at WHERE f.caseId = :caseId AND f.endedAt IS NULL")
    int endOpen(@Param("caseId") Long caseId, @Param("at") LocalDateTime at);

    /** Active grants whose case is still approved and missing, newest featured first. */
    String LIVE = """
            SELECT f.* FROM case_features f JOIN cases c ON c.id = f.case_id
            WHERE f.ended_at IS NULL AND f.expires_at > :now
              AND c.review_status = 'APPROVED' AND c.case_status = 'MISSING'
            ORDER BY f.featured_at DESC, f.id DESC
            """;

    @Query(value = LIVE, nativeQuery = true)
    List<CaseFeature> findLive(@Param("now") LocalDateTime now);
}
