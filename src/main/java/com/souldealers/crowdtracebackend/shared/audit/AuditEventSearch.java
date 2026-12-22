package com.souldealers.crowdtracebackend.shared.audit;

import com.souldealers.crowdtracebackend.shared.CursorResponse;

/** Read-only search over the append-only audit log, newest first. Callers enforce Super Admin access. */
public interface AuditEventSearch {

    /**
     * @param cursor the previous page's {@code nextCursor}
     * @param size   clamped to 1-100
     * @throws com.souldealers.crowdtracebackend.shared.ValidationException a malformed cursor
     */
    CursorResponse<AuditEventView> search(AuditEventSearchQuery query, String cursor, int size);
}
