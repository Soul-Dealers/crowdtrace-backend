package com.souldealers.crowdtracebackend.modules.casefile;

/**
 * One retention run. {@code runId} is the audit correlation id of every event the run wrote; object counts cover
 * storage removals, including leftovers from earlier runs.
 */
public record RetentionRunResult(String runId, int scanned, int cleaned, int failed, int objectsDeleted,
                                 int objectsFailed) {
}
