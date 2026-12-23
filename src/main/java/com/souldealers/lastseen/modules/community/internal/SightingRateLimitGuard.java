package com.souldealers.lastseen.modules.community.internal;

import com.souldealers.lastseen.shared.RateLimitExceededException;
import com.souldealers.lastseen.shared.RateLimitUnavailableException;
import com.souldealers.lastseen.shared.ratelimit.RateLimitDecision;
import com.souldealers.lastseen.shared.ratelimit.RateLimitScope;
import com.souldealers.lastseen.shared.ratelimit.RateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/** Sightings sent per user per hour. Call outside the sending transaction: a refund joins any open one. */
@Component
@RequiredArgsConstructor
public class SightingRateLimitGuard {
    private static final String POLICY = "user-sighting";
    private final RateLimiter rateLimiter;

    public RateLimitDecision check(Long userId) {
        final RateLimitDecision reservation;
        try {
            reservation = rateLimiter.record(RateLimitScope.USER, POLICY, userId.toString());
        } catch (DataAccessException failure) {
            throw unavailable(failure);
        }
        if (reservation.denied()) {
            refund(userId, reservation);
            throw new RateLimitExceededException(reservation);
        }
        return reservation;
    }

    public void refund(Long userId, RateLimitDecision reservation) {
        try {
            rateLimiter.release(RateLimitScope.USER, POLICY, userId.toString(), reservation.windowEndsAt());
        } catch (DataAccessException failure) {
            throw unavailable(failure);
        }
    }

    private RateLimitUnavailableException unavailable(DataAccessException failure) {
        return new RateLimitUnavailableException("Rate limit store unavailable for " + POLICY, failure);
    }
}
