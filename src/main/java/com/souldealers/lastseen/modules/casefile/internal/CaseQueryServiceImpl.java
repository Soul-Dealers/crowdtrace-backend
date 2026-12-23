package com.souldealers.lastseen.modules.casefile.internal;

import com.souldealers.lastseen.modules.casefile.AdminCaseResponse;
import com.souldealers.lastseen.modules.casefile.AdminCaseSummaryResponse;
import com.souldealers.lastseen.modules.casefile.CaseFeatureResponse;
import com.souldealers.lastseen.modules.casefile.CaseQueryService;
import com.souldealers.lastseen.modules.casefile.CaseReviewQueueQuery;
import com.souldealers.lastseen.modules.casefile.DuplicateMatchResponse;
import com.souldealers.lastseen.modules.casefile.PublicCaseCursor;
import com.souldealers.lastseen.modules.casefile.PublicCaseResponse;
import com.souldealers.lastseen.modules.casefile.PublicCaseSearchQuery;
import com.souldealers.lastseen.modules.casefile.PublicCaseSummaryResponse;
import com.souldealers.lastseen.modules.casefile.ReporterCaseResponse;
import com.souldealers.lastseen.modules.casefile.ReporterCaseSummaryResponse;
import com.souldealers.lastseen.modules.casefile.ModerationCaseRef;
import com.souldealers.lastseen.modules.casefile.CaseStatus;
import com.souldealers.lastseen.modules.casefile.ReviewStatus;
import com.souldealers.lastseen.modules.casefile.SightingCaseView;
import com.souldealers.lastseen.modules.casefile.CaseEditStatus;
import com.souldealers.lastseen.modules.casefile.internal.edit.CaseEditMapper;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseEditRepository;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseRecord;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseConsentRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseDuplicateMatchRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFeatureRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseViewRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseReviewQueueSpecification;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseSensitiveDetailsRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.PublicCaseSpecification;
import com.souldealers.lastseen.modules.identity.RequiresModerator;
import com.souldealers.lastseen.modules.identity.UserService;
import com.souldealers.lastseen.shared.CursorResponse;
import com.souldealers.lastseen.shared.NotFoundException;
import com.souldealers.lastseen.shared.PagedResponse;
import com.souldealers.lastseen.shared.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static com.souldealers.lastseen.shared.CustomMessages.CASE_NOT_FOUND;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CaseQueryServiceImpl implements CaseQueryService {
    private final CaseRecordRepository caseRepository;
    private final CaseSensitiveDetailsRepository sensitiveRepository;
    private final CaseFileRepository fileRepository;
    private final CaseViewRepository viewRepository;
    private final CaseConsentRepository consentRepository;
    private final CaseDuplicateMatchRepository matchRepository;
    private final UserService userService;
    private final CaseFeatureRepository featureRepository;
    private final CaseEditRepository editRepository;
    private final Clock clock;

    @Override
    public PublicCaseResponse getPublicCase(Long caseId) {
        return caseRepository.findByIdAndReviewStatus(caseId, ReviewStatus.APPROVED)
                .map(c -> CaseMapper.toPublic(c, fileRepository.findPublicPhotoIds(c.getId()),
                        viewRepository.countsFor(List.of(c.getId())).getOrDefault(c.getId(), 0L)))
                .orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
    }

    @Override
    public Optional<Long> findReporterId(Long caseId) {
        return caseRepository.findById(caseId).map(CaseRecord::getReporterId);
    }

    @Override
    public boolean isPublicCase(Long caseId) {
        return caseRepository.existsByIdAndReviewStatus(caseId, ReviewStatus.APPROVED);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockPublicCase(Long caseId) {
        return caseRepository.findSharedByIdAndReviewStatus(caseId, ReviewStatus.APPROVED).isPresent();
    }

    @Override
    public Optional<SightingCaseView> findSightingCase(Long caseId) {
        return caseRepository.findById(caseId).flatMap(CaseQueryServiceImpl::toSightingView);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<SightingCaseView> lockSightingCase(Long caseId) {
        return caseRepository.findSharedById(caseId).flatMap(CaseQueryServiceImpl::toSightingView);
    }

    @Override
    @RequiresModerator
    public Map<Long, String> getOpenSightingCaseNames(Collection<Long> caseIds) {
        if (caseIds.isEmpty()) {
            return Map.of();
        }
        return caseRepository.findAllById(caseIds).stream()
                .filter(c -> toSightingView(c).filter(SightingCaseView::open).isPresent())
                .collect(Collectors.toMap(CaseRecord::getId, CaseRecord::getFullName));
    }

    private static Optional<SightingCaseView> toSightingView(CaseRecord c) {
        if (c.getApprovedAt() == null) {
            return Optional.empty();
        }
        return Optional.of(new SightingCaseView(c.getId(), c.getReporterId(),
                c.getReviewStatus() == ReviewStatus.APPROVED && c.getCaseStatus() == CaseStatus.MISSING,
                c.getLastSeenDate()));
    }

    @Override
    public Map<Long, PublicCaseSummaryResponse> getPublicCaseSummaries(Collection<Long> caseIds) {
        if (caseIds.isEmpty()) {
            return Map.of();
        }
        return toPublicSummaries(caseRepository.findByIdInAndReviewStatus(caseIds, ReviewStatus.APPROVED)).stream()
                .collect(Collectors.toMap(PublicCaseSummaryResponse::id, summary -> summary));
    }

    @Override
    @RequiresModerator
    public Map<Long, ModerationCaseRef> getModerationCaseRefs(Collection<Long> caseIds) {
        if (caseIds.isEmpty()) {
            return Map.of();
        }
        return caseRepository.findAllById(caseIds).stream().collect(Collectors.toMap(CaseRecord::getId,
                c -> new ModerationCaseRef(c.getId(), c.getFullName(), c.getReviewStatus() == ReviewStatus.APPROVED)));
    }

    private List<PublicCaseSummaryResponse> toPublicSummaries(List<CaseRecord> approved) {
        List<Long> ids = approved.stream().map(CaseRecord::getId).toList();
        Map<Long, Long> thumbnails = ids.isEmpty() ? Map.of() : fileRepository.findThumbnails(ids).stream()
                .collect(Collectors.toMap(row -> row.getCaseId(), row -> row.getPhotoId()));
        Map<Long, Long> views = viewRepository.countsFor(ids);
        return approved.stream().map(c -> CaseMapper.toPublicSummary(c, thumbnails.get(c.getId()),
                views.getOrDefault(c.getId(), 0L))).toList();
    }

    @Override
    public CursorResponse<PublicCaseSummaryResponse> searchPublicCases(PublicCaseSearchQuery query, String token, int size) {
        if (size < 1 || size > 50) {
            throw new ValidationException("size must be between 1 and 50");
        }
        PublicCaseCursor cursor = token == null ? null : PublicCaseCursor.decode(token);
        List<CaseRecord> fetched = caseRepository.findBy(PublicCaseSpecification.matching(query, cursor),
                fluent -> fluent.sortBy(PublicCaseSpecification.ORDER).limit(size + 1).all());
        boolean hasNext = fetched.size() > size;
        List<CaseRecord> returned = hasNext ? fetched.subList(0, size) : fetched;
        List<PublicCaseSummaryResponse> content = toPublicSummaries(returned);
        String nextCursor = hasNext && !returned.isEmpty()
                ? new PublicCaseCursor(returned.getLast().getApprovedAt(), returned.getLast().getId()).encode() : null;
        return new CursorResponse<>(content, size, hasNext, nextCursor);
    }

    @Override
    public ReporterCaseResponse getOwnCase(Long caseId, Long reporterId) {
        CaseRecord c = caseRepository.findByIdAndReporterId(caseId, reporterId)
                .orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
        return CaseMapper.toReporter(c, sensitiveRepository.findById(caseId).orElse(null),
                fileRepository.findPublicPhotoIds(caseId), editRepository.findFirstByCaseIdOrderByIdDesc(caseId)
                        .filter(edit -> edit.getStatus() != CaseEditStatus.APPROVED)
                        .map(CaseEditMapper::toResponse).orElse(null));
    }

    @Override
    public PagedResponse<ReporterCaseSummaryResponse> listOwnCases(Long reporterId, Pageable pageable) {
        return PagedResponse.from(caseRepository.findByReporterIdOrderByCreatedAtDescIdDesc(
                reporterId, CasePageRequests.fixed(pageable)).map(CaseMapper::toReporterSummary));
    }

    @Override
    @RequiresModerator
    public AdminCaseResponse getAdminCase(Long caseId) {
        CaseRecord c = caseRepository.findById(caseId).orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
        return CaseMapper.toAdmin(c, sensitiveRepository.findById(caseId).orElse(null),
                userService.getAccountEmail(c.getReporterId()).orElse(null),
                fileRepository.findByCaseIdAndDeletedAtIsNullOrderByUploadedAtAscIdAsc(caseId),
                consentRepository.findByCaseIdOrderByAcceptedAtAscIdAsc(caseId),
                featureRepository.findByCaseIdAndEndedAtIsNull(caseId)
                        .filter(f -> f.isActive(LocalDateTime.now(clock)))
                        .map(f -> new CaseFeatureResponse(f.getId(), f.getReason(), f.getFeaturedBy(),
                                f.getFeaturedAt(), f.getExpiresAt())).orElse(null));
    }

    @Override
    @RequiresModerator
    public PagedResponse<AdminCaseSummaryResponse> listReviewQueue(CaseReviewQueueQuery query, Pageable pageable) {
        Pageable page = CasePageRequests.fixed(pageable);
        return PagedResponse.from(caseRepository.findAll(CaseReviewQueueSpecification.matching(
                        query == null ? CaseReviewQueueQuery.allPending() : query),
                PageRequest.of(page.getPageNumber(), page.getPageSize(), CaseReviewQueueSpecification.ORDER))
                .map(CaseMapper::toAdminSummary));
    }

    @Override
    @RequiresModerator
    public List<DuplicateMatchResponse> listDuplicateMatches(Long caseId) {
        return matchRepository.findByCaseIdOrderByConfidenceDescMatchedCaseIdAsc(caseId).stream()
                .map(CaseMapper::toDuplicateMatch).toList();
    }

}
