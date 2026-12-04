package com.souldealers.crowdtracebackend.modules.identity;

import java.util.Collection;
import java.util.Map;
import java.util.OptionalLong;

/**
 * Email/id lookups for admin search screens. Matches accounts in any status, including deactivated and deleted
 * ones, because history must still name who acted. Callers must already be admins.
 */
public interface AdminUserDirectory {

    /** The account id for an email, compared case-insensitively. */
    OptionalLong idByEmail(String email);

    /** Emails for the given ids; ids with no account are absent from the map. */
    Map<Long, String> emailsByIds(Collection<Long> ids);
}
