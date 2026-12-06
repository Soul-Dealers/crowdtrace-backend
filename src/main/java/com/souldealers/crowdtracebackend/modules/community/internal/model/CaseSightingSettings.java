package com.souldealers.crowdtracebackend.modules.community.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

@Entity
@Getter
@Table(name = "case_sighting_settings")
public class CaseSightingSettings {
    @Id
    @Column(name = "case_id", updatable = false)
    private long caseId;

    @Column(name = "areas_hidden", nullable = false)
    private boolean areasHidden;

    protected CaseSightingSettings() { }

    public CaseSightingSettings(long caseId, boolean areasHidden) {
        this.caseId = caseId;
        this.areasHidden = areasHidden;
    }

    public void setAreasHidden(boolean areasHidden) {
        this.areasHidden = areasHidden;
    }
}
