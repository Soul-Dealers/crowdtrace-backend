package com.souldealers.crowdtracebackend.modules.casefile;

import com.souldealers.crowdtracebackend.shared.SortDirection;
import com.souldealers.crowdtracebackend.shared.ValidationException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminCaseCursorTest {

    @Test
    void roundTripsTimestampAndDateCursors() {
        AdminCaseCursor submitted = new AdminCaseCursor(AdminCaseSort.SUBMITTED, SortDirection.DESC,
                LocalDateTime.parse("2026-10-16T12:34:56.123456"), null, 42L);
        AdminCaseCursor lastSeen = new AdminCaseCursor(AdminCaseSort.LAST_SEEN, SortDirection.ASC,
                null, LocalDate.parse("2026-02-28"), 7L);

        assertThat(AdminCaseCursor.decode(submitted.encode(), AdminCaseSort.SUBMITTED, SortDirection.DESC))
                .isEqualTo(submitted);
        assertThat(AdminCaseCursor.decode(lastSeen.encode(), AdminCaseSort.LAST_SEEN, SortDirection.ASC))
                .isEqualTo(lastSeen);
    }

    @Test
    void rejectsCursorFromAnotherSortOrDirection() {
        String token = new AdminCaseCursor(AdminCaseSort.SUBMITTED, SortDirection.DESC,
                LocalDateTime.parse("2026-10-16T12:34:56.000000"), null, 1L).encode();

        assertThatThrownBy(() -> AdminCaseCursor.decode(token, AdminCaseSort.CLOSED, SortDirection.DESC))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminCaseCursor.decode(token, AdminCaseSort.SUBMITTED, SortDirection.ASC))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void rejectsValueOfTheWrongKindForTheSort() {
        assertThatThrownBy(() -> new AdminCaseCursor(AdminCaseSort.LAST_SEEN, SortDirection.DESC,
                LocalDateTime.parse("2026-10-16T12:34:56"), null, 1L)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new AdminCaseCursor(AdminCaseSort.SUBMITTED, SortDirection.DESC,
                null, LocalDate.parse("2026-10-16"), 1L)).isInstanceOf(ValidationException.class);
    }

    @Test
    void rejectsTamperedOrOversizedTokens() {
        for (String token : new String[]{"", " ", "not base64", "A".repeat(129),
                tokenFor("a2|SUBMITTED|DESC|2026-10-16T12:34:56.123456|1"),
                tokenFor("a1|SUBMITTED|DESC|2026-10-16T12:34:56.123456|0"),
                tokenFor("a1|SUBMITTED|DESC|2026-10-16T12:34:56.123456|+1"),
                tokenFor("a1|SUBMITTED|DESC|2026-10-16T12:34:56|1"),
                tokenFor("a1|SUBMITTED|DESC|2026-10-16|1"),
                tokenFor("a1|SUBMITTED|DESC|2026-10-16T12:34:56.123456")}) {
            assertThatThrownBy(() -> AdminCaseCursor.decode(token, AdminCaseSort.SUBMITTED, SortDirection.DESC))
                    .isInstanceOf(ValidationException.class);
        }
    }

    private static String tokenFor(String payload) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
    }
}
