package com.souldealers.lastseen.modules.community.internal;

import com.souldealers.lastseen.modules.casefile.CaseQueryService;
import com.souldealers.lastseen.modules.community.SightingCheckedEvent;
import com.souldealers.lastseen.modules.community.SightingSubmittedEvent;
import com.souldealers.lastseen.modules.community.SightingVerdictOverriddenEvent;
import com.souldealers.lastseen.modules.notification.InAppNotifications;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * After a sighting commits, tells the case's reporter: a new sighting, or a moderator changing the verdict they set.
 * Tells the sender when theirs was checked, without the result.
 * A failure never undoes the sighting; the event publication stays FAILED for the notification retry job, and a
 * retry only adds what is missing.
 */
@Component
@RequiredArgsConstructor
class SightingNotifier {
    private final CaseQueryService caseQueries;
    private final InAppNotifications notifications;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void submitted(SightingSubmittedEvent event) {
        caseQueries.findReporterId(event.caseId()).ifPresent(reporter ->
                notifications.notifyNewSighting(event.eventId(), reporter, event.caseId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void overridden(SightingVerdictOverriddenEvent event) {
        caseQueries.findReporterId(event.caseId()).ifPresent(reporter ->
                notifications.notifySightingVerdictChanged(event.eventId(), reporter, event.caseId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void checked(SightingCheckedEvent event) {
        notifications.notifySightingChecked(event.eventId(), event.senderId(), event.caseId());
    }
}
