package com.souldealers.lastseen.modules.community.internal;

import com.souldealers.lastseen.modules.casefile.CaseQueryService;
import com.souldealers.lastseen.modules.casefile.CaseSightingFiles;
import com.souldealers.lastseen.modules.casefile.SightingCaseView;
import com.souldealers.lastseen.modules.casefile.SignedFileUrl;
import com.souldealers.lastseen.modules.community.MarkSightingRequest;
import com.souldealers.lastseen.modules.community.Reviewer;
import com.souldealers.lastseen.modules.community.SenderRecordResponse;
import com.souldealers.lastseen.modules.community.SightingCheckedEvent;
import com.souldealers.lastseen.modules.community.SightingDetailResponse;
import com.souldealers.lastseen.modules.community.SightingQueueItem;
import com.souldealers.lastseen.modules.community.SightingReason;
import com.souldealers.lastseen.modules.community.SightingReviewService;
import com.souldealers.lastseen.modules.community.SightingVerdict;
import com.souldealers.lastseen.modules.community.SightingVerdictOverriddenEvent;
import com.souldealers.lastseen.modules.community.internal.model.CaseSightingSettings;
import com.souldealers.lastseen.modules.community.internal.model.Sighting;
import com.souldealers.lastseen.modules.community.internal.repository.CaseSightingSettingsRepository;
import com.souldealers.lastseen.modules.community.internal.repository.SightingRepository;
import com.souldealers.lastseen.modules.identity.AccountTenure;
import com.souldealers.lastseen.modules.identity.ActorLookup;
import com.souldealers.lastseen.modules.identity.ActorView;
import com.souldealers.lastseen.shared.ConflictException;
import com.souldealers.lastseen.shared.CursorResponse;
import com.souldealers.lastseen.shared.SeekCursor;
import com.souldealers.lastseen.shared.NotFoundException;
import com.souldealers.lastseen.shared.ValidationException;
import com.souldealers.lastseen.shared.audit.AuditActor;
import com.souldealers.lastseen.shared.audit.AuditActorRole;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.souldealers.lastseen.shared.CustomMessages.CASE_NOT_FOUND;

@Service
@RequiredArgsConstructor
class SightingReviewServiceImpl implements SightingReviewService {
    static final int MAX_PUBLIC_AREA = 60;
    static final int MAX_QUEUE_SIZE = 50;
    static final int MAX_QUEUE_SCANS = 5;
    private static final String SIGHTING_NOT_FOUND = "Sighting not found";

    private final ActorLookup actorLookup;
    private final AccountTenure accountTenure;
    private final CaseQueryService caseQueryService;
    private final CaseSightingFiles sightingFiles;
    private final SightingRepository sightings;
    private final CaseSightingSettingsRepository settings;
    private final SightingAuditWriter audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<SightingDetailResponse> listForCase(String actorEmail, long caseId, Reviewer as) {
        requireAccess(actorEmail, caseId, as, false);
        List<Sighting> found = sightings.findForReview(caseId);
        Map<Long, List<Long>> photos = photosOf(found);
        Map<Long, SenderRecordResponse> records = recordsOf(found, as);
        return found.stream().map(s -> toResponse(s, photos.getOrDefault(s.getId(), List.of()),
                records.get(s.getSubmittedBy()))).toList();
    }

    @Override
    @Transactional
    public SightingDetailResponse mark(String actorEmail, long caseId, long sightingId, MarkSightingRequest request,
                                       Reviewer as) {
        Access access = requireAccess(actorEmail, caseId, as, true);
        requireOpen(access.theCase());
        SightingVerdict verdict = request.verdict();
        require(verdict != null && verdict != SightingVerdict.UNCHECKED, "verdict must be CREDIBLE or NOT_CREDIBLE");
        String publicArea = null;
        if (verdict == SightingVerdict.CREDIBLE) {
            publicArea = request.publicArea() == null ? "" : request.publicArea().strip();
            require(!publicArea.isEmpty() && publicArea.length() <= MAX_PUBLIC_AREA,
                    "publicArea must be 1-" + MAX_PUBLIC_AREA + " characters");
        }
        Sighting sighting = sightings.lockByIdAndCaseId(sightingId, caseId)
                .orElseThrow(() -> new NotFoundException(SIGHTING_NOT_FOUND));
        SightingVerdict before = sighting.getVerdict();
        SightingReason reasonBefore = sighting.getReason();
        boolean familyHadChecked = sighting.isChecked() && access.theCase().reporterId() != null
                && access.theCase().reporterId().equals(sighting.getCheckedBy());

        Instant at = clock.instant();
        SightingReason reason = verdict == SightingVerdict.NOT_CREDIBLE ? request.reason() : null;
        sighting.markChecked(verdict, publicArea, reason, access.actor().userId(),
                LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS));
        sightings.saveAndFlush(sighting);
        audit.marked(auditActor(access.actor()), sighting);
        if (as == Reviewer.MODERATOR && familyHadChecked && before != verdict) {
            events.publishEvent(SightingVerdictOverriddenEvent.of(caseId, sightingId, at));
        }
        // While the family hides areas, only the first check is announced: a later notice would give a change away.
        boolean changed = before != verdict || reasonBefore != reason;
        boolean senderSeesNews = before == SightingVerdict.UNCHECKED || (changed && !areasHidden(caseId));
        if (senderSeesNews && sighting.getSubmittedBy() != access.actor().userId()) {
            events.publishEvent(SightingCheckedEvent.of(caseId, sightingId, sighting.getSubmittedBy(), at));
        }
        return toResponse(sighting, photosOf(List.of(sighting)).getOrDefault(sightingId, List.of()),
                recordsOf(List.of(sighting), as).get(sighting.getSubmittedBy()));
    }

    @Override
    @Transactional
    public void setAreasHidden(String actorEmail, long caseId, boolean hidden, Reviewer as) {
        Access access = requireAccess(actorEmail, caseId, as, true);
        requireOpen(access.theCase());
        settings.findById(caseId).ifPresentOrElse(s -> s.setAreasHidden(hidden),
                () -> settings.save(new CaseSightingSettings(caseId, hidden)));
        settings.flush();
        audit.areasSet(auditActor(access.actor()), caseId, hidden);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean areasHidden(long caseId) {
        return settings.findById(caseId).map(CaseSightingSettings::isAreasHidden).orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean areasHidden(String actorEmail, long caseId, Reviewer as) {
        requireAccess(actorEmail, caseId, as, false);
        return areasHidden(caseId);
    }

    @Override
    @Transactional(readOnly = true)
    public CursorResponse<SightingQueueItem> queue(String cursor, int size) {
        if (size < 1 || size > MAX_QUEUE_SIZE) {
            throw new ValidationException("size must be between 1 and " + MAX_QUEUE_SIZE);
        }
        SeekCursor from = cursor == null ? null : SeekCursor.decode(cursor);
        List<SightingQueueItem> items = new ArrayList<>();
        SeekCursor lastScanned = null;
        boolean exhausted = false;
        // Sightings on frozen cases stay UNCHECKED forever, so read past them, but only a bounded number of batches
        // per request; a capped page may be short or empty and its cursor resumes after the last row scanned.
        for (int scans = 0; scans < MAX_QUEUE_SCANS && items.size() <= size; scans++) {
            Limit limit = Limit.of(size + 1);
            List<Sighting> batch = from == null ? sightings.findUncheckedFirst(limit)
                    : sightings.findUncheckedAfter(from.createdAt(), from.id(), limit);
            if (batch.isEmpty()) {
                exhausted = true;
                break;
            }
            Map<Long, String> names = caseQueryService.getOpenSightingCaseNames(
                    batch.stream().map(Sighting::getCaseId).distinct().toList());
            for (Sighting s : batch) {
                if (names.containsKey(s.getCaseId())) {
                    items.add(new SightingQueueItem(s.getId(), s.getCaseId(), names.get(s.getCaseId()), s.getSeenOn(),
                            s.getRegion(), s.getArea(), s.getCreatedAt()));
                }
            }
            Sighting last = batch.getLast();
            from = lastScanned = new SeekCursor(last.getCreatedAt(), last.getId());
            if (batch.size() < size + 1) {
                exhausted = true;
                break;
            }
        }
        if (items.size() > size) {
            List<SightingQueueItem> page = List.copyOf(items.subList(0, size));
            return new CursorResponse<>(page, size, true,
                    new SeekCursor(page.getLast().createdAt(), page.getLast().id()).encode());
        }
        return new CursorResponse<>(items, size, !exhausted, exhausted ? null : lastScanned.encode());
    }

    @Override
    @Transactional(readOnly = true)
    public void requireSightingPhoto(String actorEmail, long caseId, long sightingId, long fileId, Reviewer as) {
        requireAccess(actorEmail, caseId, as, false);
        requirePhotoOf(caseId, sightingId, fileId);
    }

    private void requirePhotoOf(long caseId, long sightingId, long fileId) {
        if (!sightings.existsByIdAndCaseId(sightingId, caseId) || !sightings.hasPhoto(sightingId, fileId)) {
            throw new NotFoundException("File not found");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public SignedFileUrl photoUrl(String actorEmail, long caseId, long sightingId, long fileId, Reviewer as) {
        requireAccess(actorEmail, caseId, as, false);
        requirePhotoOf(caseId, sightingId, fileId);
        return sightingFiles.familyPhotoUrl(caseId, fileId);
    }

    private record Access(ActorView actor, SightingCaseView theCase) { }

    /** The case's reporter for FAMILY, a moderator or super admin for MODERATOR; anyone else is told 404. */
    private Access requireAccess(String actorEmail, long caseId, Reviewer as, boolean lock) {
        ActorView actor = actorLookup.byEmail(actorEmail);
        Optional<SightingCaseView> found = lock ? caseQueryService.lockSightingCase(caseId)
                : caseQueryService.findSightingCase(caseId);
        SightingCaseView theCase = found.orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
        boolean allowed = switch (as) {
            case FAMILY -> theCase.reporterId() != null && theCase.reporterId().equals(actor.userId());
            case MODERATOR -> switch (actor.role()) {
                case MODERATOR, SUPER_ADMIN -> true;
                case REGISTERED_USER -> false;
            };
        };
        if (!allowed) {
            throw new NotFoundException(CASE_NOT_FOUND);
        }
        return new Access(actor, theCase);
    }

    private static void requireOpen(SightingCaseView theCase) {
        if (!theCase.open()) {
            throw new ConflictException("This case is no longer missing");
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new ValidationException(message);
        }
    }

    private Map<Long, List<Long>> photosOf(List<Sighting> found) {
        Map<Long, List<Long>> byId = new HashMap<>();
        if (found.isEmpty()) {
            return byId;
        }
        for (var link : sightings.findPhotoLinks(found.stream().map(Sighting::getId).toList())) {
            byId.computeIfAbsent(link.getSightingId(), k -> new ArrayList<>()).add(link.getFileId());
        }
        return byId;
    }

    /** Each sender's track record, for moderators; the family gets none, so senders stay fully unnamed to them. */
    private Map<Long, SenderRecordResponse> recordsOf(List<Sighting> found, Reviewer as) {
        if (as != Reviewer.MODERATOR || found.isEmpty()) {
            return Map.of();
        }
        Set<Long> senders = found.stream().map(Sighting::getSubmittedBy).collect(Collectors.toSet());
        Map<Long, Long> helped = sightings.countHelped(senders).stream().collect(Collectors.toMap(
                SightingRepository.HelpedTotal::getUserId, SightingRepository.HelpedTotal::getTotal));
        Map<Long, SenderRecordResponse> records = new HashMap<>();
        accountTenure.memberSince(senders).forEach((id, since) ->
                records.put(id, new SenderRecordResponse(since, helped.getOrDefault(id, 0L))));
        return records;
    }

    /** Mirrors identity's AuditRoleMapper, which is internal to identity. */
    private static AuditActor auditActor(ActorView actor) {
        return AuditActor.user(actor.userId(), switch (actor.role()) {
            case REGISTERED_USER -> AuditActorRole.REGISTERED_USER;
            case MODERATOR -> AuditActorRole.MODERATOR;
            case SUPER_ADMIN -> AuditActorRole.SUPER_ADMIN;
        });
    }

    private static SightingDetailResponse toResponse(Sighting s, List<Long> photoFileIds,
                                                     SenderRecordResponse senderRecord) {
        return new SightingDetailResponse(s.getId(), s.getSeenOn(), s.getRegion(), s.getArea(), s.getDetails(),
                s.getVerdict(), s.getPublicArea(), photoFileIds, s.getCreatedAt(), s.getCheckedAt(), s.getReason(),
                senderRecord);
    }
}
