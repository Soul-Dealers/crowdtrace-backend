package com.souldealers.crowdtracebackend.shared.analytics;

import com.souldealers.crowdtracebackend.shared.ValidationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("fast")
class AnalyticsWindowTest {
    private static final LocalDateTime T = LocalDateTime.of(2026, 1, 1, 0, 0);

    @Test
    void picksDayUpTo31Days() {
        assertThat(AnalyticsWindow.of(T, T.plusDays(31), null).bucket()).isEqualTo(AnalyticsBucket.DAY);
        assertThat(AnalyticsWindow.of(T, T.plusDays(32), null).bucket()).isEqualTo(AnalyticsBucket.WEEK);
    }

    @Test
    void picksWeekUpTo182Days() {
        assertThat(AnalyticsWindow.of(T, T.plusDays(182), null).bucket()).isEqualTo(AnalyticsBucket.WEEK);
        assertThat(AnalyticsWindow.of(T, T.plusDays(183), null).bucket()).isEqualTo(AnalyticsBucket.MONTH);
    }

    @Test
    void rejectsEmptyAndInvertedAndTooLongRanges() {
        assertThatThrownBy(() -> AnalyticsWindow.of(T, T, null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AnalyticsWindow.of(T, T.minusSeconds(1), null))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AnalyticsWindow.of(T, T.plusDays(733), null))
                .isInstanceOf(ValidationException.class);
        assertThat(AnalyticsWindow.of(T, T.plusDays(732), "VOLTA").region()).isEqualTo("VOLTA");
    }

    @Test
    void weekBucketsStartOnMonday() {
        LocalDateTime wednesday = LocalDateTime.of(2026, 10, 7, 9, 30);
        assertThat(wednesday.getDayOfWeek()).isEqualTo(DayOfWeek.WEDNESDAY);
        AnalyticsWindow window = AnalyticsWindow.of(wednesday, wednesday.plusDays(40), null);

        List<LocalDateTime> keys = window.bucketKeys();

        assertThat(window.bucket()).isEqualTo(AnalyticsBucket.WEEK);
        assertThat(keys.getFirst()).isEqualTo(LocalDateTime.of(2026, 10, 5, 0, 0));
        for (int i = 1; i < keys.size(); i++) {
            assertThat(keys.get(i)).isEqualTo(keys.get(i - 1).plusDays(7));
        }
        assertThat(keys.getLast()).isBefore(window.to());
        assertThat(keys.getLast().plusDays(7)).isAfterOrEqualTo(window.to());
        assertThat(keys).allMatch(key -> key.getDayOfWeek() == DayOfWeek.MONDAY);
    }

    @Test
    void dayKeysStartAtMidnightOfTheFirstDay() {
        AnalyticsWindow window = AnalyticsWindow.of(LocalDateTime.of(2026, 11, 4, 15, 0),
                LocalDateTime.of(2026, 11, 18, 15, 0), null);

        assertThat(window.bucket()).isEqualTo(AnalyticsBucket.DAY);
        assertThat(window.bucketKeys()).hasSize(15)
                .startsWith(LocalDateTime.of(2026, 11, 4, 0, 0))
                .endsWith(LocalDateTime.of(2026, 11, 18, 0, 0));
    }

    @Test
    void monthKeysCoverPartialMonths() {
        AnalyticsWindow window = AnalyticsWindow.of(LocalDateTime.of(2026, 1, 15, 0, 0),
                LocalDateTime.of(2026, 9, 10, 0, 0), null);

        assertThat(window.bucket()).isEqualTo(AnalyticsBucket.MONTH);
        assertThat(window.bucketKeys()).hasSize(9)
                .startsWith(LocalDateTime.of(2026, 1, 1, 0, 0))
                .endsWith(LocalDateTime.of(2026, 9, 1, 0, 0));
    }

    @Test
    void bucketCountsTotalAndMissingKey() {
        BucketCounts counts = new BucketCounts(Map.of(T, 3L, T.plusDays(1), 4L));

        assertThat(counts.total()).isEqualTo(7);
        assertThat(counts.at(T.plusDays(1))).isEqualTo(4);
        assertThat(counts.at(T.plusDays(2))).isZero();
    }

    @Test
    void sqlUnitsMatchPostgresDateTrunc() {
        assertThat(AnalyticsBucket.DAY.sqlUnit()).isEqualTo("day");
        assertThat(AnalyticsBucket.WEEK.sqlUnit()).isEqualTo("week");
        assertThat(AnalyticsBucket.MONTH.sqlUnit()).isEqualTo("month");
    }
}
