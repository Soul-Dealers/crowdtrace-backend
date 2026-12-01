package com.souldealers.crowdtracebackend.modules.casefile;

import java.util.List;

/**
 * What is due for retention cleanup right now. A later run uses later cutoffs and skips cases reopened or restored
 * in between, so this is a snapshot, not a promise. {@code pendingObjectRemovals} counts report files already
 * deleted in the database whose storage object is still to be removed.
 */
public record RetentionPreview(RetentionCutoffsView cutoffs, List<RetentionDueCase> cases, int pendingObjectRemovals) {
}
