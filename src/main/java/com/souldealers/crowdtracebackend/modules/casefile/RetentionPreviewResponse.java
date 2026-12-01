package com.souldealers.crowdtracebackend.modules.casefile;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** What the next retention run would clean, for Super Admins. Ids and counts only. */
public record RetentionPreviewResponse(RetentionMode mode, RetentionCutoffsView cutoffs,
                                       Map<RetentionReason, Integer> totals, List<RetentionDueCase> cases,
                                       int pendingObjectRemovals) {

    static RetentionPreviewResponse of(RetentionMode mode, RetentionPreview preview) {
        Map<RetentionReason, Integer> totals = new EnumMap<>(RetentionReason.class);
        Arrays.stream(RetentionReason.values()).forEach(reason -> totals.put(reason, 0));
        preview.cases().forEach(due -> totals.merge(due.reason(), 1, Integer::sum));
        return new RetentionPreviewResponse(mode, preview.cutoffs(), totals, preview.cases(),
                preview.pendingObjectRemovals());
    }
}
