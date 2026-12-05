package com.souldealers.crowdtracebackend.shared.analytics;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

/** Trend bucket size; {@link #truncate} matches Postgres {@code date_trunc(sqlUnit(), t)} (weeks start Monday). */
public enum AnalyticsBucket {
    DAY, WEEK, MONTH;

    public String sqlUnit() {
        return name().toLowerCase();
    }

    public LocalDateTime truncate(LocalDateTime t) {
        LocalDateTime day = t.truncatedTo(ChronoUnit.DAYS);
        return switch (this) {
            case DAY -> day;
            case WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> day.withDayOfMonth(1);
        };
    }

    LocalDateTime next(LocalDateTime key) {
        return switch (this) {
            case DAY -> key.plusDays(1);
            case WEEK -> key.plusWeeks(1);
            case MONTH -> key.plusMonths(1);
        };
    }
}
