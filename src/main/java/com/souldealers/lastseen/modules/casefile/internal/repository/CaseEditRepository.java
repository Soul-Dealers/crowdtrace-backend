package com.souldealers.lastseen.modules.casefile.internal.repository;

import com.souldealers.lastseen.modules.casefile.CaseEditStatus;
import com.souldealers.lastseen.modules.casefile.CaseEditSummaryResponse;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseEdit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface CaseEditRepository extends JpaRepository<CaseEdit, Long> {
    Optional<CaseEdit> findByCaseIdAndStatus(Long caseId, CaseEditStatus status);

    Optional<CaseEdit> findFirstByCaseIdOrderByIdDesc(Long caseId);

    /** A taken-down case's edit is held back until the case is restored. */
    @Query(value = """
            SELECT new com.souldealers.lastseen.modules.casefile.CaseEditSummaryResponse(
                e.id, c.id, c.fullName, c.age, c.region, e.submittedAt)
            FROM CaseEdit e JOIN CaseRecord c ON c.id = e.caseId
            WHERE e.status = com.souldealers.lastseen.modules.casefile.CaseEditStatus.PENDING
              AND c.reviewStatus = com.souldealers.lastseen.modules.casefile.ReviewStatus.APPROVED
            ORDER BY e.submittedAt, e.id
            """, countQuery = """
            SELECT COUNT(e) FROM CaseEdit e JOIN CaseRecord c ON c.id = e.caseId
            WHERE e.status = com.souldealers.lastseen.modules.casefile.CaseEditStatus.PENDING
              AND c.reviewStatus = com.souldealers.lastseen.modules.casefile.ReviewStatus.APPROVED
            """)
    Page<CaseEditSummaryResponse> findWaiting(Pageable pageable);
}
