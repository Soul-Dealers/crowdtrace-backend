package com.souldealers.lastseen.modules.casefile;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Builder;

import java.time.LocalDate;
import java.util.List;

/** The case's complete public details as they should be; photoFileIds lists every photo to keep or add. */
@Builder(toBuilder = true)
public record EditCaseRequest(
        @NotNull @Min(0) Long expectedCaseVersion,
        @NotBlank @Size(max = 255) String fullName,
        @NotNull @Min(0) @Max(130) Integer age,
        @NotNull Gender gender,
        @NotNull @ValidLastSeenDate LocalDate lastSeenDate,
        @NotNull GhanaRegion region,
        @NotBlank @Size(max = 500) String lastSeenLocation,
        @NotBlank String physicalDescription,
        @NotBlank String clothing,
        @NotBlank String circumstances,
        @NotBlank @Size(max = 32) String publicContactNumber,
        @Size(max = 2) List<@NotBlank @Size(max = 32) String> additionalContactNumbers,
        @NotNull @Size(max = 5) List<@NotNull @Positive Long> photoFileIds) {
}
