package com.souldealers.crowdtracebackend.modules.community.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseSensitiveDataPurgedEvent;
import com.souldealers.crowdtracebackend.modules.community.internal.repository.SightingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Runs inside the retention cleaner's transaction, so the sightings go exactly when the case's sensitive data does. */
@Component
@RequiredArgsConstructor
class SightingPurgeListener {
    private final SightingRepository sightings;

    @EventListener
    void on(CaseSensitiveDataPurgedEvent event) {
        sightings.deleteByCase(event.caseId());
        sightings.deleteSettingsByCase(event.caseId());
    }
}
