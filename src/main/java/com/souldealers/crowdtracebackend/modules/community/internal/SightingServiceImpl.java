package com.souldealers.crowdtracebackend.modules.community.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseQueryService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseSightingFiles;
import com.souldealers.crowdtracebackend.modules.casefile.SightingCaseView;
import com.souldealers.crowdtracebackend.modules.community.OwnSightingResponse;
import com.souldealers.crowdtracebackend.modules.community.SightingService;
import com.souldealers.crowdtracebackend.modules.community.SightingSubmittedEvent;
import com.souldealers.crowdtracebackend.modules.community.SubmitSightingRequest;
import com.souldealers.crowdtracebackend.modules.community.internal.model.Sighting;
import com.souldealers.crowdtracebackend.modules.community.internal.repository.SightingRepository;
import com.souldealers.crowdtracebackend.shared.ConflictException;
import com.souldealers.crowdtracebackend.shared.NotFoundException;
import com.souldealers.crowdtracebackend.shared.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static com.souldealers.crowdtracebackend.shared.CustomMessages.CASE_NOT_FOUND;

@Service
@RequiredArgsConstructor
class SightingServiceImpl implements SightingService {
    static final int MAX_AREA = 80;
    static final int MAX_DETAILS = 1000;
    static final int MAX_PHOTOS = 3;
    private static final ZoneId ACCRA = ZoneId.of("Africa/Accra");

    private final SightingRepository sightings;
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
        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OwnSightingResponse> listOwn(long userId, long caseId) {
        return sightings.findBySubmittedByAndCaseIdOrderByCreatedAtDescIdDesc(userId, caseId).stream()
                .map(SightingServiceImpl::toResponse).toList();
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

    private static OwnSightingResponse toResponse(Sighting s) {
        return new OwnSightingResponse(s.getId(), s.getSeenOn(), s.getArea(), s.isChecked() ? "CHECKED" : "RECEIVED",
                s.getCreatedAt());
    }
}
