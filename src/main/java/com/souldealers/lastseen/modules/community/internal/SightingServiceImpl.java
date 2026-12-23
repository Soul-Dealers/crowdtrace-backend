package com.souldealers.lastseen.modules.community.internal;

import com.souldealers.lastseen.modules.casefile.CaseQueryService;
import com.souldealers.lastseen.modules.casefile.CaseSightingFiles;
import com.souldealers.lastseen.modules.casefile.PublicCaseSummaryResponse;
import com.souldealers.lastseen.modules.casefile.SightingCaseView;
import com.souldealers.lastseen.modules.community.OwnCaseSightingResponse;
import com.souldealers.lastseen.modules.community.OwnSightingResponse;
import com.souldealers.lastseen.modules.community.OwnSightingState;
import com.souldealers.lastseen.modules.community.OwnSightingsResponse;
import com.souldealers.lastseen.modules.community.SightingService;
import com.souldealers.lastseen.modules.community.SightingSubmittedEvent;
import com.souldealers.lastseen.modules.community.SubmitSightingRequest;
import com.souldealers.lastseen.modules.community.internal.model.CaseSightingSettings;
import com.souldealers.lastseen.modules.community.internal.model.Sighting;
import com.souldealers.lastseen.modules.community.internal.repository.CaseSightingSettingsRepository;
import com.souldealers.lastseen.modules.community.internal.repository.SightingRepository;
import com.souldealers.lastseen.shared.ConflictException;
import com.souldealers.lastseen.shared.CursorResponse;
import com.souldealers.lastseen.shared.NotFoundException;
import com.souldealers.lastseen.shared.SeekCursor;
import com.souldealers.lastseen.shared.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.souldealers.lastseen.shared.CustomMessages.CASE_NOT_FOUND;

@Service
@RequiredArgsConstructor
class SightingServiceImpl implements SightingService {
    static final int MAX_AREA = 80;
    static final int MAX_DETAILS = 1000;
    static final int MAX_PHOTOS = 3;
    static final int MAX_PAGE_SIZE = 50;
    private static final ZoneId ACCRA = ZoneId.of("Africa/Accra");

    private final SightingRepository sightings;
    private final CaseSightingSettingsRepository settings;
    private final CaseQueryService caseQueryService;
    private final CaseSightingFiles sightingFiles;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    @Override
    @Transactional
    public OwnSightingResponse submit(long caseId, long userId, SubmitSightingRequest request) {
        // Shared lock first: a resolve or takedown either waits for this sighting or has already happened.
        SightingCaseView theCase = caseQueryService.lockSightingCase(caseId)
                .orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
        if (!theCase.open()) {
            // A taken-down case is gone as far as the sender knows; an approved one is merely no longer missing.
            if (!caseQueryService.isPublicCase(caseId)) {
                throw new NotFoundException(CASE_NOT_FOUND);
            }
            throw new ConflictException("This case is no longer missing");
        }
        String area = request.area().strip();
        String details = request.details().strip();
        require(!area.isEmpty() && area.length() <= MAX_AREA, "area must be 1-" + MAX_AREA + " characters");
        require(!details.isEmpty() && details.length() <= MAX_DETAILS,
                "details must be 1-" + MAX_DETAILS + " characters");
        LocalDate today = LocalDate.now(clock.withZone(ACCRA));
        require(!request.seenOn().isBefore(theCase.lastSeenDate()), "seenOn cannot be before the date last seen");
        require(!request.seenOn().isAfter(today), "seenOn cannot be in the future");
        List<Long> photoIds = request.photoFileIds() == null ? List.of() : request.photoFileIds();
        require(photoIds.size() <= MAX_PHOTOS, "at most " + MAX_PHOTOS + " photos");
        require(photoIds.stream().distinct().count() == photoIds.size(), "photoFileIds must be distinct");

        Sighting saved = sightings.save(Sighting.send(caseId, userId, request.seenOn(), request.region(), area,
                details, now()));
        if (!photoIds.isEmpty()) {
            sightingFiles.attach(caseId, userId, photoIds);
            for (int position = 0; position < photoIds.size(); position++) {
                sightings.linkPhoto(saved.getId(), photoIds.get(position), position);
            }
        }
        events.publishEvent(SightingSubmittedEvent.of(caseId, saved.getId()));
        return toResponse(saved, false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OwnSightingResponse> listOwn(long userId, long caseId) {
        List<Sighting> own = sightings.findBySubmittedByAndCaseIdOrderByCreatedAtDescIdDesc(userId, caseId);
        // Read after the sightings, so a result marked once areas were hidden is never shown.
        boolean hidden = !casesHidingAreas(List.of(caseId)).isEmpty();
        return own.stream()
                .map(s -> toResponse(s, hidden)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public OwnSightingsResponse listAllOwn(long userId, String token, int size) {
        require(size >= 1 && size <= MAX_PAGE_SIZE, "size must be between 1 and " + MAX_PAGE_SIZE);
        SeekCursor cursor = token == null ? null : SeekCursor.decode(token);
        Limit limit = Limit.of(size + 1);
        List<Sighting> fetched = cursor == null ? sightings.findOwnFirst(userId, limit)
                : sightings.findOwnAfter(userId, cursor.createdAt(), cursor.id(), limit);
        boolean hasNext = fetched.size() > size;
        List<Sighting> page = hasNext ? fetched.subList(0, size) : fetched;
        List<Long> caseIds = page.stream().map(Sighting::getCaseId).distinct().toList();
        Map<Long, PublicCaseSummaryResponse> visible = caseIds.isEmpty() ? Map.of()
                : caseQueryService.getPublicCaseSummaries(caseIds);
        Set<Long> hiding = casesHidingAreas(caseIds);
        List<OwnCaseSightingResponse> content = page.stream().filter(s -> visible.containsKey(s.getCaseId()))
                .map(s -> new OwnCaseSightingResponse(s.getCaseId(), visible.get(s.getCaseId()).fullName(),
                        toResponse(s, hiding.contains(s.getCaseId())))).toList();
        // The cursor follows the last row read, not the last one shown, so hidden cases never end the list early.
        String next = hasNext ? new SeekCursor(page.getLast().getCreatedAt(), page.getLast().getId()).encode() : null;
        return new OwnSightingsResponse(sightings.countHelpedForSender(userId),
                new CursorResponse<>(content, size, hasNext, next));
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new ValidationException(message);
        }
    }

    /** Microseconds match Postgres precision. */
    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    private Set<Long> casesHidingAreas(Collection<Long> caseIds) {
        return settings.findAllById(caseIds).stream().filter(CaseSightingSettings::isAreasHidden)
                .map(CaseSightingSettings::getCaseId).collect(Collectors.toSet());
    }

    /** Families hide areas when a sighting could endanger someone, so the sender is not told the result either. */
    private static OwnSightingResponse toResponse(Sighting s, boolean hidden) {
        OwnSightingState state = switch (s.getVerdict()) {
            case UNCHECKED -> OwnSightingState.RECEIVED;
            case CREDIBLE -> hidden ? OwnSightingState.CHECKED : OwnSightingState.HELPED;
            case NOT_CREDIBLE -> hidden ? OwnSightingState.CHECKED : OwnSightingState.NOT_A_MATCH;
        };
        return new OwnSightingResponse(s.getId(), s.getSeenOn(), s.getArea(), state, hidden ? null : s.getReason(),
                s.getCreatedAt());
    }
}
