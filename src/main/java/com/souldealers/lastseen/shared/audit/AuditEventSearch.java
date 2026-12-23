package com.souldealers.lastseen.shared.audit;

import com.souldealers.lastseen.shared.CursorResponse;

/** Read-only search over the append-only audit log, newest first. Callers enforce Super Admin access. */
public interface AuditEventSearch {

    /**
     * @param cursor the previous page's {@code nextCursor}
     * @param size   clamped to 1-100
     * @throws com.souldealers.lastseen.shared.ValidationException a malformed cursor
     */
    CursorResponse<AuditEventView> search(AuditEventSearchQuery query, String cursor, int size);
}
