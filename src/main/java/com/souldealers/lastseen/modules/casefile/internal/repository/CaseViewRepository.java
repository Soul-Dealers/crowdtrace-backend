package com.souldealers.lastseen.modules.casefile.internal.repository;

import com.souldealers.lastseen.modules.casefile.internal.model.CaseViewCount;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public interface CaseViewRepository extends Repository<CaseViewCount, Long> {
    /** One atomic statement, so simultaneous views all count. Returns 0 when the case is not public. */
    @Modifying
    @Query(value = """
            INSERT INTO case_views (case_id, view_count)
            SELECT id, 1 FROM cases WHERE id = :caseId AND review_status = 'APPROVED'
            ON CONFLICT (case_id) DO UPDATE SET view_count = case_views.view_count + 1
            """, nativeQuery = true)
    int incrementIfPublic(@Param("caseId") long caseId);

    @Query("SELECT v FROM CaseViewCount v WHERE v.caseId IN :caseIds")
    List<CaseViewCount> findCounts(@Param("caseIds") Collection<Long> caseIds);

    /** Totals by case id; a case nobody has opened is left out. */
    default Map<Long, Long> countsFor(Collection<Long> caseIds) {
        return caseIds.isEmpty() ? Map.of() : findCounts(caseIds).stream()
                .collect(Collectors.toMap(CaseViewCount::getCaseId, CaseViewCount::getViewCount));
    }
}
