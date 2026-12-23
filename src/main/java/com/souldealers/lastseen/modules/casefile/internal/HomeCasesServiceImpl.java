package com.souldealers.lastseen.modules.casefile.internal;

import com.souldealers.lastseen.modules.casefile.CaseFeatureService;
import com.souldealers.lastseen.modules.casefile.CaseStatus;
import com.souldealers.lastseen.modules.casefile.HomeCasesService;
import com.souldealers.lastseen.modules.casefile.PublicCaseSummaryResponse;
import com.souldealers.lastseen.modules.casefile.PublicHomeResponse;
import com.souldealers.lastseen.modules.casefile.ReviewStatus;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseFeature;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseRecord;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFeatureRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseViewRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseThumbnail;
import com.souldealers.lastseen.modules.casefile.internal.repository.HomeCaseQueries;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class HomeCasesServiceImpl implements HomeCasesService {
    static final int RECENT = 6, ROTATION = 6, FOUND_SAFE = 4;

    private final HomeCaseQueries queries;
    private final CaseFeatureRepository features;
    private final CaseRecordRepository cases;
    private final CaseFileRepository files;
    private final CaseViewRepository views;
    private final Clock clock;

    /** Read-write only for the day's first call, which stores the rotation. Default READ COMMITTED is required. */
    @Override
    @Transactional
    public PublicHomeResponse getHome() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> featured = features.findLive(now).stream().map(CaseFeature::getCaseId).limit(CaseFeatureService.MAX_ACTIVE).toList();
        List<Long> recent = queries.recentlyMissing(RECENT + featured.size()).stream()
                .filter(id -> !featured.contains(id)).limit(RECENT).toList();
        Set<Long> shown = new HashSet<>(featured);
        shown.addAll(recent);
        List<Long> rotation = todaysRotation(now, shown);
        List<Long> foundSafe = queries.recentlyFoundSafe(FOUND_SAFE);
        long openCount = queries.openCount();
        long foundSafeCount = queries.foundSafeCount();

        // Each query above saw its own snapshot; recheck every section against one load so a case that changed
        // in between appears at most once and only where its current status belongs.
        Set<Long> all = new LinkedHashSet<>(featured);
        all.addAll(recent);
        all.addAll(rotation);
        all.addAll(foundSafe);
        Map<Long, PublicCaseSummaryResponse> loaded = summaries(all);
        Set<Long> used = new HashSet<>();
        return new PublicHomeResponse(
                pick(featured, loaded, CaseStatus.MISSING, used),
                pick(recent, loaded, CaseStatus.MISSING, used),
                pick(rotation, loaded, CaseStatus.MISSING, used).stream().limit(ROTATION).toList(),
                pick(foundSafe, loaded, CaseStatus.FOUND_SAFE, used),
                openCount, foundSafeCount);
    }

    /** Today's stored set, minus cases shown above. Members no longer eligible drop out; gaps refill tomorrow. */
    private List<Long> todaysRotation(LocalDateTime now, Set<Long> shown) {
        var day = now.toLocalDate();
        if (!queries.rotationPicked(day) && queries.claimRotation(day, now)) {
            List<Long> picked = queries.rotationCandidates(ROTATION + shown.size()).stream()
                    .filter(id -> !shown.contains(id)).limit(ROTATION).toList();
            queries.storeRotation(day, picked);
            return picked;
        }
        return queries.rotation(day).stream().filter(id -> !shown.contains(id)).toList();
    }

    private static List<PublicCaseSummaryResponse> pick(List<Long> ids, Map<Long, PublicCaseSummaryResponse> loaded,
                                                        CaseStatus status, Set<Long> used) {
        List<PublicCaseSummaryResponse> result = new ArrayList<>();
        for (Long id : ids) {
            PublicCaseSummaryResponse summary = loaded.get(id);
            if (summary != null && summary.caseStatus() == status && used.add(id)) result.add(summary);
        }
        return result;
    }

    private Map<Long, PublicCaseSummaryResponse> summaries(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        List<CaseRecord> approved = cases.findByIdInAndReviewStatus(ids, ReviewStatus.APPROVED);
        Map<Long, Long> thumbnails = files.findThumbnails(ids).stream()
                .collect(Collectors.toMap(CaseThumbnail::getCaseId, CaseThumbnail::getPhotoId));
        Map<Long, Long> viewCounts = views.countsFor(ids);
        return approved.stream().map(c -> CaseMapper.toPublicSummary(c, thumbnails.get(c.getId()),
                        viewCounts.getOrDefault(c.getId(), 0L)))
                .collect(Collectors.toMap(PublicCaseSummaryResponse::id, Function.identity()));
    }
}
