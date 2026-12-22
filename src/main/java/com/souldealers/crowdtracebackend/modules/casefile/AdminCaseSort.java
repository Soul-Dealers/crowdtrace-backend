package com.souldealers.crowdtracebackend.modules.casefile;

/**
 * The orders the admin case table supports, each backed by a {@code (column, id)} index. Sorting by a nullable
 * column lists only the cases where it is set.
 */
public enum AdminCaseSort {
    SUBMITTED("submitted_at", false),
    PUBLISHED("approved_at", true),
    RESOLVED("resolved_at", true),
    CLOSED("closed_at", true),
    UPDATED("updated_at", false),
    LAST_SEEN("last_seen_date", false);

    private final String column;
    private final boolean nullable;

    AdminCaseSort(String column, boolean nullable) {
        this.column = column;
        this.nullable = nullable;
    }

    public String column() {
        return column;
    }

    public boolean nullable() {
        return nullable;
    }

    /** {@code LAST_SEEN} sorts a calendar date; every other sort a timestamp. */
    public boolean dateValued() {
        return this == LAST_SEEN;
    }
}
