package com.souldealers.crowdtracebackend.modules.community;

import java.time.LocalDate;
import java.util.List;

/**
 * What the public case page shows of credible sightings.
 *
 * @param last14Days exactly 14 daily counts ending today (Africa/Accra), zeros included
 * @param recent     credible sightings from the same 14 days, newest seen date first, at most 10
 */
public record PublicSightingsResponse(List<DayCount> last14Days, List<PublicSighting> recent) {

    public record DayCount(LocalDate date, int count) { }

    /** @param publicArea the family's chosen public place; null when the family hides areas */
    public record PublicSighting(LocalDate seenOn, String publicArea) { }
}
