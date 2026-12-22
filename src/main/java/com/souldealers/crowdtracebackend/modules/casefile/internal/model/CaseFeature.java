package com.souldealers.crowdtracebackend.modules.casefile.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** One feature grant. Only {@code endedAt} ever changes; a renewal is a new grant. */
@Entity
@Table(name = "case_features")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class CaseFeature {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(updatable = false)
    private Long id;

    @Column(name = "case_id", nullable = false, updatable = false)
    private Long caseId;

    @Column(name = "featured_by", nullable = false, updatable = false)
    private Long featuredBy;

    @Column(name = "reason", nullable = false, updatable = false, length = 200)
    private String reason;

    /** When the case was first featured in this run of renewals; orders the featured section. */
    @Column(name = "featured_at", nullable = false, updatable = false)
    private LocalDateTime featuredAt;

    @Column(name = "granted_at", nullable = false, updatable = false)
    private LocalDateTime grantedAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private LocalDateTime expiresAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;

    public boolean isActive(LocalDateTime now) {
        return endedAt == null && expiresAt.isAfter(now);
    }

    public void end(LocalDateTime at) {
        endedAt = at;
    }
}
