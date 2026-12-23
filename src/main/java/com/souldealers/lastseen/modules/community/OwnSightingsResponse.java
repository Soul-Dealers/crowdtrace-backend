package com.souldealers.lastseen.modules.community;

import com.souldealers.lastseen.shared.CursorResponse;

/**
 * One page of the caller's sightings.
 *
 * @param helped how many of all their sightings helped; leaves out cases whose family hides sighting areas, so the
 *               count never gives away a result the list does not show
 */
public record OwnSightingsResponse(long helped, CursorResponse<OwnCaseSightingResponse> sightings) {
}
