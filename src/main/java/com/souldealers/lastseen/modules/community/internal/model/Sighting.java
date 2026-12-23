package com.souldealers.lastseen.modules.community.internal.model;

import com.souldealers.lastseen.modules.casefile.GhanaRegion;
import com.souldealers.lastseen.modules.community.SightingReason;
import com.souldealers.lastseen.modules.community.SightingVerdict;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Getter
@Table(name = "sightings")
public class Sighting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", updatable = false)
    private Long id;

    @Column(name = "case_id", nullable = false, updatable = false)
    private long caseId;

    @Column(name = "submitted_by", nullable = false, updatable = false)
    private long submittedBy;

    @Column(name = "seen_on", nullable = false, updatable = false)
    private LocalDate seenOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "region", nullable = false, length = 32, updatable = false)
    private GhanaRegion region;

    @Column(name = "area", nullable = false, length = 80, updatable = false)
    private String area;

    @Column(name = "details", nullable = false, length = 1000, updatable = false)
    private String details;

    @Enumerated(EnumType.STRING)
    @Column(name = "verdict", nullable = false, length = 16)
    private SightingVerdict verdict;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", length = 32)
    private SightingReason reason;

    @Column(name = "public_area", length = 60)
    private String publicArea;

    @Column(name = "checked_by")
    private Long checkedBy;

    @Column(name = "checked_at")
    private LocalDateTime checkedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Sighting() { }

    public static Sighting send(long caseId, long submittedBy, LocalDate seenOn, GhanaRegion region, String area,
                                String details, LocalDateTime createdAt) {
        Sighting sighting = new Sighting();
        sighting.caseId = caseId;
        sighting.submittedBy = submittedBy;
        sighting.seenOn = seenOn;
        sighting.region = region;
        sighting.area = area;
        sighting.details = details;
        sighting.verdict = SightingVerdict.UNCHECKED;
        sighting.createdAt = createdAt;
        return sighting;
    }

    /** The latest mark wins. publicArea is required for CREDIBLE and must be null for NOT_CREDIBLE; reason is the reverse and optional. */
    public void markChecked(SightingVerdict verdict, String publicArea, SightingReason reason, long checkerId,
                            LocalDateTime now) {
        this.verdict = verdict;
        this.publicArea = publicArea;
        this.reason = reason;
        this.checkedBy = checkerId;
        this.checkedAt = now;
    }

    public boolean isChecked() {
        return verdict != SightingVerdict.UNCHECKED;
    }
}
