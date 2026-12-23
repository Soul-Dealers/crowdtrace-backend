package com.souldealers.lastseen.modules.casefile;

/** Counts how often public case pages are opened. Keeps a total only, never who viewed. */
public interface CaseViewService {
    /** Adds one view to an approved case; anything else is not found. */
    void recordView(Long caseId);
}
