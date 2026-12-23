package com.souldealers.lastseen.modules.governance.internal.repository;

import com.souldealers.lastseen.modules.governance.internal.model.CaseReview;

/** Insert-only persistence fragment for case reviews. */
public interface CaseReviewWriter {
    CaseReview saveAndFlush(CaseReview review);
}
