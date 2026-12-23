package com.souldealers.lastseen.modules.notification;

/** Id-only: a moderator accepted or rejected the reporter's edit of an approved case. */
public record CaseEditDecidedEvent(String eventId, Long caseId, Long reporterId, boolean approved) {

    public static CaseEditDecidedEvent of(long auditId, Long caseId, Long reporterId, boolean approved) {
        return new CaseEditDecidedEvent("case-edit:" + auditId, caseId, reporterId, approved);
    }
}
