package com.souldealers.lastseen.modules.casefile.internal.model;

import com.souldealers.lastseen.modules.casefile.CaseEditStatus;
import com.souldealers.lastseen.modules.casefile.EditCaseRequest;
import com.souldealers.lastseen.modules.casefile.Gender;
import com.souldealers.lastseen.modules.casefile.GhanaRegion;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** A reporter's proposed version of an approved case's public details. */
@Entity
@Table(name = "case_edits")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CaseEdit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "case_id", nullable = false, updatable = false)
    private Long caseId;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private CaseEditStatus status;
    @Column(name = "full_name", nullable = false, length = 255)
    private String fullName;
    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "age", nullable = false, columnDefinition = "smallint")
    private int age;
    @Enumerated(EnumType.STRING)
    @Column(name = "gender", nullable = false, length = 32)
    private Gender gender;
    @Column(name = "last_seen_date", nullable = false)
    private LocalDate lastSeenDate;
    @Enumerated(EnumType.STRING)
    @Column(name = "region", nullable = false, length = 32)
    private GhanaRegion region;
    @Column(name = "last_seen_location", nullable = false, length = 500)
    private String lastSeenLocation;
    @Column(name = "physical_description", nullable = false, columnDefinition = "text")
    private String physicalDescription;
    @Column(name = "clothing", nullable = false, columnDefinition = "text")
    private String clothing;
    @Column(name = "circumstances", nullable = false, columnDefinition = "text")
    private String circumstances;
    @Column(name = "public_contact_number", nullable = false, length = 32)
    private String publicContactNumber;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "additional_contact_numbers", nullable = false, columnDefinition = "text[]")
    private List<String> additionalContactNumbers;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "photo_ids", nullable = false, columnDefinition = "bigint[]")
    private List<Long> photoIds;
    @Column(name = "note", length = 2000)
    private String note;
    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;
    @Column(name = "decided_by")
    private Long decidedBy;
    @Column(name = "decided_at")
    private LocalDateTime decidedAt;
    @Version
    private Long version;

    public static CaseEdit pending(Long caseId) {
        CaseEdit edit = new CaseEdit();
        edit.caseId = caseId;
        edit.status = CaseEditStatus.PENDING;
        return edit;
    }

    public void propose(EditCaseRequest r, LocalDateTime at) {
        fullName = r.fullName();
        age = r.age();
        gender = r.gender();
        lastSeenDate = r.lastSeenDate();
        region = r.region();
        lastSeenLocation = r.lastSeenLocation();
        physicalDescription = r.physicalDescription();
        clothing = r.clothing();
        circumstances = r.circumstances();
        publicContactNumber = r.publicContactNumber();
        additionalContactNumbers = r.additionalContactNumbers() == null ? List.of()
                : List.copyOf(r.additionalContactNumbers());
        photoIds = List.copyOf(r.photoFileIds());
        submittedAt = at;
    }

    public void decide(CaseEditStatus decision, Long moderatorId, String decisionNote, LocalDateTime at) {
        if (status != CaseEditStatus.PENDING || decision == CaseEditStatus.PENDING) {
            throw new IllegalStateException("Only a pending edit can be decided");
        }
        status = decision;
        decidedBy = moderatorId;
        note = decisionNote;
        decidedAt = at;
    }
}
