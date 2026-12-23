package com.souldealers.lastseen.modules.governance;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The note is required to reject and is shown to the reporter; it is ignored when approving. */
public record DecideCaseEditRequest(@NotNull @Min(0) Long expectedEditVersion, @Size(max = 2000) String note) {
}
