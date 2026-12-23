package com.souldealers.lastseen.modules.community.internal.repository;

import com.souldealers.lastseen.modules.community.internal.model.Sighting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Limit;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SightingRepository extends JpaRepository<Sighting, Long> {

    List<Sighting> findBySubmittedByAndCaseIdOrderByCreatedAtDescIdDesc(long submittedBy, long caseId);

    @Query("SELECT s FROM Sighting s WHERE s.submittedBy = :userId ORDER BY s.createdAt DESC, s.id DESC")
    List<Sighting> findOwnFirst(@Param("userId") long userId, Limit limit);

    @Query("SELECT s FROM Sighting s WHERE s.submittedBy = :userId AND (s.createdAt < :createdAt "
            + "OR (s.createdAt = :createdAt AND s.id < :id)) ORDER BY s.createdAt DESC, s.id DESC")
    List<Sighting> findOwnAfter(@Param("userId") long userId, @Param("createdAt") LocalDateTime createdAt,
                                @Param("id") long id, Limit limit);

    /** What the sender may be told: leaves out cases that hide sighting areas, and marks on one's own sighting. */
    @Query("SELECT count(s) FROM Sighting s WHERE s.submittedBy = :userId AND s.checkedBy <> s.submittedBy AND s.verdict = "
            + "com.souldealers.lastseen.modules.community.SightingVerdict.CREDIBLE AND NOT EXISTS (SELECT 1 FROM "
            + "CaseSightingSettings c WHERE c.caseId = s.caseId AND c.areasHidden = true)")
    long countHelpedForSender(@Param("userId") long userId);

    /** For moderators: every credible sighting of each sender, except ones they marked themselves. */
    @Query("SELECT s.submittedBy AS userId, count(s) AS total FROM Sighting s WHERE s.submittedBy IN :userIds "
            + "AND s.checkedBy <> s.submittedBy AND s.verdict = "
            + "com.souldealers.lastseen.modules.community.SightingVerdict.CREDIBLE GROUP BY s.submittedBy")
    List<HelpedTotal> countHelped(@Param("userIds") Collection<Long> userIds);

    interface HelpedTotal {
        long getUserId();
        long getTotal();
    }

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
            + "CASE WHEN s.verdict = com.souldealers.lastseen.modules.community.SightingVerdict.UNCHECKED "
            + "THEN 0 ELSE 1 END, s.createdAt DESC, s.id DESC")
    List<Sighting> findForReview(@Param("caseId") long caseId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Sighting s WHERE s.id = :id AND s.caseId = :caseId")
    Optional<Sighting> lockByIdAndCaseId(@Param("id") long id, @Param("caseId") long caseId);

    /** The moderator queue: unchecked sightings, oldest first, from the start. */
    @Query("SELECT s FROM Sighting s WHERE s.verdict = "
            + "com.souldealers.lastseen.modules.community.SightingVerdict.UNCHECKED "
            + "ORDER BY s.createdAt, s.id")
    List<Sighting> findUncheckedFirst(Limit limit);

    @Query("SELECT s FROM Sighting s WHERE s.verdict = "
            + "com.souldealers.lastseen.modules.community.SightingVerdict.UNCHECKED "
            + "AND (s.createdAt > :createdAt OR (s.createdAt = :createdAt AND s.id > :id)) "
            + "ORDER BY s.createdAt, s.id")
    List<Sighting> findUncheckedAfter(@Param("createdAt") LocalDateTime createdAt, @Param("id") long id, Limit limit);

    /** The public counts: credible sightings per seen day in a window, from the partial credible index. */
    String CREDIBLE_BY_DAY = "SELECT seen_on AS seenOn, count(*) AS total FROM sightings WHERE case_id = :caseId "
            + "AND verdict = 'CREDIBLE' AND seen_on BETWEEN :first AND :last GROUP BY seen_on";

    /** The public list: the same window as the counts, newest seen day first, in the credible index's own order. */
    String RECENT_CREDIBLE = "SELECT seen_on AS seenOn, public_area AS publicArea FROM sightings "
            + "WHERE case_id = :caseId AND verdict = 'CREDIBLE' AND seen_on BETWEEN :first AND :last "
            + "ORDER BY seen_on DESC, id DESC LIMIT :limit";

    @Query(value = CREDIBLE_BY_DAY, nativeQuery = true)
    List<DayTotal> countCredibleByDay(@Param("caseId") long caseId, @Param("first") java.time.LocalDate first,
                                      @Param("last") java.time.LocalDate last);

    @Query(value = RECENT_CREDIBLE, nativeQuery = true)
    List<RecentCredible> findRecentCredible(@Param("caseId") long caseId, @Param("first") java.time.LocalDate first,
                                           @Param("last") java.time.LocalDate last, @Param("limit") int limit);

    interface DayTotal {
        java.time.LocalDate getSeenOn();

        long getTotal();
    }

    interface RecentCredible {
        java.time.LocalDate getSeenOn();

        String getPublicArea();
    }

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
