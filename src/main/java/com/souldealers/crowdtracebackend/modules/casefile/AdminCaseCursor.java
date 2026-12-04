package com.souldealers.crowdtracebackend.modules.casefile;

import com.souldealers.crowdtracebackend.shared.SortDirection;
import com.souldealers.crowdtracebackend.shared.ValidationException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.Base64;
import java.util.Locale;

/**
 * Opaque seek boundary for the admin case table: the last row's sort value and id. It records its sort and
 * direction so a cursor cannot be replayed against a different order. {@code date} is set only for
 * {@link AdminCaseSort#LAST_SEEN}, {@code timestamp} for every other sort.
 */
public record AdminCaseCursor(AdminCaseSort sort, SortDirection direction, LocalDateTime timestamp, LocalDate date,
                              long id) {
    public static final int MAX_TOKEN_LENGTH = 128;
    private static final String VERSION = "a1";
    private static final DateTimeFormatter TIMESTAMP_FORMAT = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 6, 6, true)
            .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    public AdminCaseCursor {
        if (sort == null || direction == null || id <= 0) {
            throw invalidCursor();
        }
        if (sort.dateValued()) {
            if (date == null || timestamp != null || date.getYear() < 1 || date.getYear() > 9999) {
                throw invalidCursor();
            }
        } else if (timestamp == null || date != null || timestamp.getYear() < 1 || timestamp.getYear() > 9999
                || timestamp.getNano() % 1_000 != 0) {
            throw invalidCursor();
        }
    }

    public String encode() {
        String value = sort.dateValued() ? DATE_FORMAT.format(date) : TIMESTAMP_FORMAT.format(timestamp);
        String payload = String.join("|", VERSION, sort.name(), direction.name(), value, Long.toString(id));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws ValidationException a malformed token, or one issued for another sort or direction */
    public static AdminCaseCursor decode(String token, AdminCaseSort expectedSort, SortDirection expectedDirection) {
        if (token == null || token.isBlank() || token.length() > MAX_TOKEN_LENGTH) {
            throw invalidCursor();
        }
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8)
                    .split("\\|", -1);
            if (parts.length != 5 || !VERSION.equals(parts[0]) || !expectedSort.name().equals(parts[1])
                    || !expectedDirection.name().equals(parts[2])) {
                throw invalidCursor();
            }
            LocalDateTime timestamp = expectedSort.dateValued() ? null : LocalDateTime.parse(parts[3], TIMESTAMP_FORMAT);
            LocalDate date = expectedSort.dateValued() ? LocalDate.parse(parts[3], DATE_FORMAT) : null;
            AdminCaseCursor cursor = new AdminCaseCursor(expectedSort, expectedDirection, timestamp, date,
                    Long.parseLong(parts[4]));
            if (!cursor.encode().equals(token)) {
                throw invalidCursor();
            }
            return cursor;
        } catch (IllegalArgumentException | DateTimeParseException exception) {
            throw invalidCursor();
        }
    }

    private static ValidationException invalidCursor() {
        return new ValidationException("cursor is invalid");
    }
}
