package com.souldealers.crowdtracebackend.modules.community.internal.repository;

import com.souldealers.crowdtracebackend.modules.community.internal.model.Sighting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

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

    /** Unchecked first, then newest. */
    @Query("SELECT s FROM Sighting s WHERE s.caseId = :caseId ORDER BY "
            + "CASE WHEN s.verdict = com.souldealers.crowdtracebackend.modules.community.SightingVerdict.UNCHECKED "
            + "THEN 0 ELSE 1 END, s.createdAt DESC, s.id DESC")
    List<Sighting> findForReview(@Param("caseId") long caseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Sighting s WHERE s.id = :id AND s.caseId = :caseId")
    Optional<Sighting> lockByIdAndCaseId(@Param("id") long id, @Param("caseId") long caseId);

    /** The moderator queue: unchecked sightings, oldest first, from the start. */
    @Query("SELECT s FROM Sighting s WHERE s.verdict = "
            + "com.souldealers.crowdtracebackend.modules.community.SightingVerdict.UNCHECKED "
            + "ORDER BY s.createdAt, s.id")
    List<Sighting> findUncheckedFirst(Limit limit);

    @Query("SELECT s FROM Sighting s WHERE s.verdict = "
            + "com.souldealers.crowdtracebackend.modules.community.SightingVerdict.UNCHECKED "
            + "AND (s.createdAt > :createdAt OR (s.createdAt = :createdAt AND s.id > :id)) "
            + "ORDER BY s.createdAt, s.id")
    List<Sighting> findUncheckedAfter(@Param("createdAt") LocalDateTime createdAt, @Param("id") long id, Limit limit);

    boolean existsByIdAndCaseId(long id, long caseId);

    /** Live photos only, in the order they were sent. */
    @Query(value = "SELECT sp.sighting_id AS sightingId, sp.file_id AS fileId FROM sighting_photos sp "
            + "JOIN case_files f ON f.id = sp.file_id WHERE sp.sighting_id IN (:sightingIds) "
            + "AND f.deleted_at IS NULL ORDER BY sp.sighting_id, sp.position", nativeQuery = true)
    List<PhotoLink> findPhotoLinks(@Param("sightingIds") List<Long> sightingIds);

    @Query(value = "SELECT count(*) > 0 FROM sighting_photos WHERE sighting_id = :sightingId AND file_id = :fileId",
            nativeQuery = true)
    boolean hasPhoto(@Param("sightingId") long sightingId, @Param("fileId") long fileId);

    interface PhotoLink {
        long getSightingId();

        long getFileId();
    }
}
