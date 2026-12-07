package com.souldealers.crowdtracebackend.modules.community.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseQueryService;
import com.souldealers.crowdtracebackend.modules.casefile.SightingCaseView;
import com.souldealers.crowdtracebackend.modules.community.PublicSightingService;
import com.souldealers.crowdtracebackend.modules.community.PublicSightingsResponse;
import com.souldealers.crowdtracebackend.modules.community.PublicSightingsResponse.DayCount;
import com.souldealers.crowdtracebackend.modules.community.PublicSightingsResponse.PublicSighting;
import com.souldealers.crowdtracebackend.modules.community.SightingReviewService;
import com.souldealers.crowdtracebackend.modules.community.internal.repository.SightingRepository;
import com.souldealers.crowdtracebackend.shared.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static com.souldealers.crowdtracebackend.shared.CustomMessages.CASE_NOT_FOUND;

@Service
@RequiredArgsConstructor
class PublicSightingServiceImpl implements PublicSightingService {
    static final int DAYS = 14;
    static final int RECENT = 10;
    private static final ZoneId ACCRA = ZoneId.of("Africa/Accra");

    private final CaseQueryService caseQueryService;
    private final SightingReviewService reviewService;
    private final SightingRepository sightings;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public PublicSightingsResponse forCase(long caseId) {
        boolean open = caseQueryService.findSightingCase(caseId).map(SightingCaseView::open).orElse(false);
        if (!open && !caseQueryService.isPublicCase(caseId)) {
            throw new NotFoundException(CASE_NOT_FOUND);
        }
        LocalDate today = LocalDate.now(clock.withZone(ACCRA));
        LocalDate first = today.minusDays(DAYS - 1);
        Map<LocalDate, Integer> counts = new HashMap<>();
        List<PublicSighting> recent = List.of();
        if (open) {
            sightings.countCredibleByDay(caseId, first, today)
                    .forEach(row -> counts.put(row.getSeenOn(), (int) row.getTotal()));
            boolean hidden = reviewService.areasHidden(caseId);
            recent = sightings.findRecentCredible(caseId, first, today, RECENT).stream()
                    .map(s -> new PublicSighting(s.getSeenOn(), hidden ? null : s.getPublicArea())).toList();
        }
        List<DayCount> days = IntStream.range(0, DAYS).mapToObj(first::plusDays)
                .map(d -> new DayCount(d, counts.getOrDefault(d, 0))).toList();
        return new PublicSightingsResponse(days, recent);
    }
}
