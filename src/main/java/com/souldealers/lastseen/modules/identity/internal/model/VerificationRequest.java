package com.souldealers.lastseen.modules.identity.internal.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.souldealers.lastseen.modules.identity.VerificationStatus;
import com.souldealers.lastseen.modules.identity.VerificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "verification_requests", indexes = {
        @Index(name = "idx_verification_requests_queue", columnList = "status, created_at")
})
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class VerificationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @JsonIgnore
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_type", nullable = false, length = 32)
    private VerificationType verificationType;

    /** Written evidence: older requests and direct grants. Every other request has a file instead. */
    @Column(name = "evidence_reference", length = 1024)
    @JsonIgnore
    private String evidenceReference;

    @Column(name = "evidence_file_id", updatable = false)
    @JsonIgnore
    private Long evidenceFileId;

    @Column(name = "evidence_content_type", length = 100, updatable = false)
    @JsonIgnore
    private String evidenceContentType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private VerificationStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewer_id")
    @JsonIgnore
    private User reviewer;

    @Column(name = "review_notes", length = 2000)
    @JsonIgnore
    private String reviewNotes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "revoked_by")
    @JsonIgnore
    private User revokedBy;

    @Column(name = "revocation_notes", length = 2000)
    @JsonIgnore
    private String revocationNotes;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime reviewedAt;

    private LocalDateTime revokedAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
