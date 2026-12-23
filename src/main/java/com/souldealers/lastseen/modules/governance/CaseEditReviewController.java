package com.souldealers.lastseen.modules.governance;

import com.souldealers.lastseen.modules.casefile.CaseEditService;
import com.souldealers.lastseen.modules.casefile.CaseEditSummaryResponse;
import com.souldealers.lastseen.modules.identity.RequiresModerator;
import com.souldealers.lastseen.shared.ApiResponse;
import com.souldealers.lastseen.shared.PagedResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Moderators deciding a reporter's changes to an approved case. The edit itself is on the review detail. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/review")
@Tag(name = "Administration")
@SecurityRequirement(name = "bearerAuth")
public class CaseEditReviewController {
    private static final String PROBLEM = "#/components/schemas/ProblemDetail";
    private static final String ERRORS = "Errors use ProblemDetail: 401 unauthenticated, 403 not a moderator or "
            + "own case, 404 unknown case, 409 the edit changed or was already decided.";
    private final CaseEditService editService;

    @GetMapping("/edits")
    @RequiresModerator
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK", content = @Content(schema = @Schema(ref = "#/components/schemas/CaseEditListResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Moderator role required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "List waiting case edits", description = "Changes to approved cases, oldest first.")
    public ApiResponse<PagedResponse<CaseEditSummaryResponse>> waiting(@ParameterObject Pageable pageable) {
        return ApiResponse.success(editService.listPending(pageable), "Case edits retrieved successfully");
    }

    @PostMapping("/cases/{id}/edits/{editId}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequiresModerator
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "Decided"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid request", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Moderator role required, or own case", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Unknown case", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "The edit changed, was already decided, or the case is not live", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "Accept a case edit", description = "Publishes the proposed details and photos. " + ERRORS)
    public void approve(Authentication authentication, @PathVariable Long id, @PathVariable Long editId,
                        @Valid @RequestBody DecideCaseEditRequest request) {
        editService.approve(authentication.getName(), id, editId, request.expectedEditVersion());
    }

    @PostMapping("/cases/{id}/edits/{editId}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequiresModerator
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "Decided"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid request", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Moderator role required, or own case", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Unknown case", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "The edit changed, was already decided, or the case is not live", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "Turn down a case edit", description = "Keeps the approved version public. The note is "
            + "required and shown to the reporter. " + ERRORS)
    public void reject(Authentication authentication, @PathVariable Long id, @PathVariable Long editId,
                       @Valid @RequestBody DecideCaseEditRequest request) {
        editService.reject(authentication.getName(), id, editId, request.expectedEditVersion(), request.note());
    }
}
