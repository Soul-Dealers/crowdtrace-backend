package com.souldealers.crowdtracebackend.modules.casefile.internal.repository;

import java.time.LocalDateTime;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Modifying;
import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CaseFileRepository extends JpaRepository<CaseFile, Long> {
    List<CaseFile> findByCaseIdAndDeletedAtIsNullOrderByUploadedAtAscIdAsc(Long caseId);
    Optional<CaseFile> findByIdAndCaseIdAndDeletedAtIsNull(Long id, Long caseId);
    boolean existsByCaseIdAndPurposeAndDeletedAtIsNull(Long caseId, CaseFilePurpose purpose);
    List<CaseFile> findByUploadedByAndCaseIdIsNullAndDeletedAtIsNull(Long uploadedBy);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<CaseFile> findAllByIdInOrderByIdAsc(List<Long> ids);

    List<CaseFile> findByCaseIdAndPurposeAndDeletedAtIsNull(Long caseId, CaseFilePurpose purpose);

    /** Rows already deleted whose storage objects have not been removed yet: the retention sweep's work list. */
    List<CaseFile> findByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(CaseFilePurpose purpose);

    @Modifying
    @Transactional
    @Query("UPDATE CaseFile f SET f.storageDeletedAt = :at WHERE f.id = :id AND f.storageDeletedAt IS NULL")
    int markStorageDeleted(@Param("id") Long id, @Param("at") LocalDateTime at);

    long countByCaseIdAndPurposeAndDeletedAtIsNull(Long caseId, CaseFilePurpose purpose);

    @Query(value = """
            SELECT DISTINCT ON (case_id) case_id AS caseId, id AS photoId
            FROM case_files
            WHERE case_id IN (:caseIds) AND purpose = 'PHOTO' AND visibility = 'PUBLIC' AND deleted_at IS NULL
            ORDER BY case_id, uploaded_at, id
            """, nativeQuery = true)
    List<CaseThumbnail> findThumbnails(@Param("caseIds") Collection<Long> caseIds);

    /** Same filter as the thumbnails: the photos the public photo endpoint will serve, oldest first. */
    @Query(value = """
            SELECT id FROM case_files
            WHERE case_id = :caseId AND purpose = 'PHOTO' AND visibility = 'PUBLIC' AND deleted_at IS NULL
            ORDER BY uploaded_at, id
            """, nativeQuery = true)
    List<Long> findPublicPhotoIds(@Param("caseId") Long caseId);

    long countByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(CaseFilePurpose purpose);
}
