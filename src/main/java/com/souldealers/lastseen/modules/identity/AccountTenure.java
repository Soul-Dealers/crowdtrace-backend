package com.souldealers.lastseen.modules.identity;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;

/** When accounts were created. */
public interface AccountTenure {

    /** The day each known account was created, keyed by user id; unknown ids are left out. */
    Map<Long, LocalDate> memberSince(Collection<Long> userIds);
}
