package com.souldealers.crowdtracebackend.modules.casefile;

/** Published synchronously, inside the retention transaction, once a case's sensitive data is purged. */
public record CaseSensitiveDataPurgedEvent(long caseId) {}
