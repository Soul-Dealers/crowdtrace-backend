package com.souldealers.crowdtracebackend.modules.casefile;

/**
 * Counts for one retention run, filled in as the run goes so the caller still has them if the run throws part-way.
 * {@code skipped} cases were due when selected but no longer due under their lock (reopened or restored). Object
 * counts cover storage removals, including leftovers from earlier runs. Not thread-safe: one run, one thread.
 */
public final class RetentionRunCounts {
    private int scanned;
    private int cleaned;
    private int failed;
    private int objectsDeleted;
    private int objectsFailed;

    public int scanned() { return scanned; }
    public int cleaned() { return cleaned; }
    public int failed() { return failed; }
    public int skipped() { return scanned - cleaned - failed; }
    public int objectsDeleted() { return objectsDeleted; }
    public int objectsFailed() { return objectsFailed; }

    public void scanned(int cases) { scanned = cases; }
    public void caseCleaned() { cleaned++; }
    public void caseFailed() { failed++; }
    public void objectDeleted() { objectsDeleted++; }
    public void objectFailed() { objectsFailed++; }

    @Override
    public String toString() {
        return "scanned=" + scanned + " cleaned=" + cleaned + " skipped=" + skipped() + " failed=" + failed
                + " objectsDeleted=" + objectsDeleted + " objectsFailed=" + objectsFailed;
    }
}
