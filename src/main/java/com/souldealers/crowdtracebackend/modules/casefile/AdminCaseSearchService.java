package com.souldealers.crowdtracebackend.modules.casefile;

import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.CursorResponse;

import java.util.List;

/** The admin master table over every case in any state, keyset-paged by the query's sort. */
public interface AdminCaseSearchService {

    /**
     * @param cursor the previous page's {@code nextCursor}, used with the same sort and direction
     * @param size   clamped to 1-100
     * @throws com.souldealers.crowdtracebackend.shared.ValidationException a cursor that is malformed or was
     *         issued for another sort or direction
     */
    @RequiresModerator
    CursorResponse<AdminCaseListItem> search(AdminCaseSearchQuery query, String cursor, int size);

    /** Ids of every file ever attached to the case, including files since deleted. */
    @RequiresModerator
    List<Long> fileIdsOf(long caseId);
}
