package com.souldealers.lastseen.modules.casefile.internal.edit;

import com.souldealers.lastseen.modules.notification.CaseEditDecidedEvent;
import com.souldealers.lastseen.modules.notification.InAppNotifications;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Tells the reporter their edit was decided. A failure stays FAILED for the notification retry job. */
@Component
@RequiredArgsConstructor
class CaseEditNotifier {
    private final InAppNotifications notifications;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void decided(CaseEditDecidedEvent event) {
        notifications.notifyCaseEditDecided(event.eventId(), event.reporterId(), event.caseId(), event.approved());
    }
}
