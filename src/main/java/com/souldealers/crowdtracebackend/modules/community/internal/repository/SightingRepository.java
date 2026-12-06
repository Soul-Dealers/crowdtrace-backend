package com.souldealers.crowdtracebackend.modules.community.internal.repository;

import com.souldealers.crowdtracebackend.modules.community.internal.model.Sighting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SightingRepository extends JpaRepository<Sighting, Long> {

    List<Sighting> findBySubmittedByAndCaseIdOrderByCreatedAtDescIdDesc(long submittedBy, long caseId);

    @Modifying
    @Query(value = "INSERT INTO sighting_photos (sighting_id, file_id, position) VALUES (:sightingId, :fileId, :position)",
            nativeQuery = true)
    void linkPhoto(@Param("sightingId") long sightingId, @Param("fileId") long fileId, @Param("position") int position);

    /** Its photo links go with it, by the foreign key's cascade. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Sighting s WHERE s.caseId = :caseId")
    void deleteByCase(@Param("caseId") long caseId);

    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM case_sighting_settings WHERE case_id = :caseId", nativeQuery = true)
    void deleteSettingsByCase(@Param("caseId") long caseId);
}
