package com.souldealers.lastseen.modules.casefile.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Read-only view of a case's total; written only through CaseViewRepository's atomic increment. */
@Entity
@Table(name = "case_views")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CaseViewCount {
    @Id
    @Column(name = "case_id", updatable = false)
    private Long caseId;

    @Column(name = "view_count", nullable = false, updatable = false)
    private long viewCount;
}
