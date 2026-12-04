package com.souldealers.crowdtracebackend.modules.casefile;

import com.souldealers.crowdtracebackend.shared.SortDirection;
import com.souldealers.crowdtracebackend.shared.ValidationException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * Filters for the admin case table, all optional and combined with AND. Timestamp ranges include
 * {@code From} and exclude {@code To}; last-seen dates include both ends. {@code q} is a case id when it is
 * all digits, otherwise a literal name fragment of at least {@value #MIN_NAME_QUERY} characters.
 */
public record AdminCaseSearchQuery(AdminCaseSort sort, SortDirection direction, Set<ReviewStatus> reviewStatuses,
                                   Set<CaseStatus> caseStatuses, Set<GhanaRegion> regions, Set<Gender> genders,
                                   Boolean priorityMinor, Boolean duplicateFlag, Integer ageMin, Integer ageMax,
                                   LocalDateTime submittedFrom, LocalDateTime submittedTo,
                                   LocalDateTime publishedFrom, LocalDateTime publishedTo,
                                   LocalDateTime resolvedFrom, LocalDateTime resolvedTo,
                                   LocalDateTime closedFrom, LocalDateTime closedTo,
                                   LocalDateTime updatedFrom, LocalDateTime updatedTo,
                                   LocalDate lastSeenFrom, LocalDate lastSeenTo, String q, Long reporterId) {
    public static final int MIN_NAME_QUERY = 3;

    public AdminCaseSearchQuery {
        sort = sort == null ? AdminCaseSort.SUBMITTED : sort;
        direction = direction == null ? SortDirection.DESC : direction;
        reviewStatuses = reviewStatuses == null ? Set.of() : Set.copyOf(reviewStatuses);
        caseStatuses = caseStatuses == null ? Set.of() : Set.copyOf(caseStatuses);
        regions = regions == null ? Set.of() : Set.copyOf(regions);
        genders = genders == null ? Set.of() : Set.copyOf(genders);
        if (ageMin != null && (ageMin < 0 || ageMin > 130) || ageMax != null && (ageMax < 0 || ageMax > 130)) {
            throw new ValidationException("ageMin and ageMax must be between 0 and 130");
        }
        if (ageMin != null && ageMax != null && ageMin > ageMax) {
            throw new ValidationException("ageMin must not exceed ageMax");
        }
        requireOrdered("submitted", submittedFrom, submittedTo);
        requireOrdered("published", publishedFrom, publishedTo);
        requireOrdered("resolved", resolvedFrom, resolvedTo);
        requireOrdered("closed", closedFrom, closedTo);
        requireOrdered("updated", updatedFrom, updatedTo);
        if (lastSeenFrom != null && lastSeenTo != null && lastSeenFrom.isAfter(lastSeenTo)) {
            throw new ValidationException("lastSeenFrom must not be after lastSeenTo");
        }
        q = q == null || q.isBlank() ? null : q.strip();
        if (q != null && !isCaseId(q) && q.length() < MIN_NAME_QUERY) {
            throw new ValidationException("q must be a case id or at least " + MIN_NAME_QUERY + " characters");
        }
    }

    /** True when {@code q} looks up one case by id rather than searching names. */
    public boolean qIsCaseId() {
        return q != null && isCaseId(q);
    }

    private static boolean isCaseId(String value) {
        return value.length() <= 18 && value.chars().allMatch(c -> c >= '0' && c <= '9');
    }

    private static void requireOrdered(String name, LocalDateTime from, LocalDateTime to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ValidationException(name + "From must not be after " + name + "To");
        }
    }
}
