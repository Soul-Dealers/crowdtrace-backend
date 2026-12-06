package com.souldealers.crowdtracebackend.modules.governance;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFileAccessService;
import com.souldealers.crowdtracebackend.modules.casefile.SignedFileUrl;
import com.souldealers.crowdtracebackend.modules.community.MarkSightingRequest;
import com.souldealers.crowdtracebackend.modules.community.Reviewer;
import com.souldealers.crowdtracebackend.modules.community.SightingDetailResponse;
import com.souldealers.crowdtracebackend.modules.community.SightingQueueItem;
import com.souldealers.crowdtracebackend.modules.community.SightingReviewService;
import com.souldealers.crowdtracebackend.modules.community.SightingSettingsRequest;
import com.souldealers.crowdtracebackend.modules.community.SightingSettingsResponse;
import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.ApiResponse;
import com.souldealers.crowdtracebackend.shared.CursorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Moderators reading and marking sightings; the family's rules apply with Reviewer.MODERATOR. */
@RestController
@RequiredArgsConstructor
@RequiresModerator
@Tag(name = "Sightings")
public class AdminSightingController {
    private static final String PROBLEM = "#/components/schemas/ProblemDetail";
    private static final String FORBIDDEN = "Moderator role required";

    private final SightingReviewService reviewService;
    private final CaseFileAccessService fileAccess;

    @GetMapping("/api/v1/admin/sightings")
    @Operation(summary = "List unchecked sightings", description = "Unchecked sightings of cases that are still "
            + "missing, oldest first. Pass nextCursor back as cursor; size is 1 to 50. Never names who sent it.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/SightingQueueListApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid size or "
                    + "cursor", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<CursorResponse<SightingQueueItem>> queue(
            @RequestParam(required = false) String cursor,
            @Parameter(description = "Page size (1-50)") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(reviewService.queue(cursor, size), "Sightings retrieved successfully");
    }

    @GetMapping("/api/v1/admin/cases/{caseId}/sightings")
    @Operation(summary = "List the sightings of a case", description = "Every sighting of the case, unchecked first "
            + "and then newest. Readable after the case is resolved.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/SightingDetailListApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "No such "
                    + "approved case", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<List<SightingDetailResponse>> forCase(Authentication authentication,
                                                             @PathVariable Long caseId) {
        return ApiResponse.success(reviewService.listForCase(authentication.getName(), caseId, Reviewer.MODERATOR),
                "Sightings retrieved successfully");
    }

    @PutMapping(path = "/api/v1/admin/cases/{caseId}/sightings/{sightingId}/verdict",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Mark a sighting as a moderator", description = "Same rules as the family's mark. The latest "
            + "mark wins and is audited; changing a verdict the family set tells them.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/SightingDetailApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "UNCHECKED, or "
                    + "CREDIBLE without a valid publicArea", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "No such case "
                    + "or sighting", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "The case is no "
                    + "longer missing", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<SightingDetailResponse> mark(Authentication authentication, @PathVariable Long caseId,
                                                    @PathVariable Long sightingId,
                                                    @Valid @RequestBody MarkSightingRequest request) {
        return ApiResponse.success(reviewService.mark(authentication.getName(), caseId, sightingId, request,
                Reviewer.MODERATOR), "Sighting marked");
    }

    @GetMapping("/api/v1/admin/cases/{caseId}/sighting-settings")
    @Operation(summary = "Read the sighting settings", description = "Whether the public case hides where credible "
            + "sightings were. Readable after the case is resolved.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/SightingSettingsApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "No such "
                    + "approved case", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<SightingSettingsResponse> readSettings(Authentication authentication,
                                                              @PathVariable Long caseId) {
        return ApiResponse.success(new SightingSettingsResponse(
                reviewService.areasHidden(authentication.getName(), caseId, Reviewer.MODERATOR)),
                "Sighting settings retrieved successfully");
    }

    @PutMapping(path = "/api/v1/admin/cases/{caseId}/sighting-settings", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Hide or show sighting areas publicly", description = "With areasHidden true the public case "
            + "shows that credible sightings exist but not where. Audited.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "Saved"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "No such "
                    + "approved case", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "The case is no "
                    + "longer missing", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public void settings(Authentication authentication, @PathVariable Long caseId,
                         @Valid @RequestBody SightingSettingsRequest request) {
        reviewService.setAreasHidden(authentication.getName(), caseId, request.areasHidden(), Reviewer.MODERATOR);
    }

    @GetMapping("/api/v1/admin/cases/{caseId}/sightings/{sightingId}/photos/{fileId}")
    @Operation(summary = "Get a sighting photo", description = "Redirects to a signed inline link to a photo of that "
            + "sighting. Each grant is audited. The redirect is not cacheable.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "302", description = "Redirect to a "
                    + "signed photo URL", headers = @Header(name = "Location", required = true,
                    description = "The signed photo URL", schema = @Schema(type = "string", format = "uri"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = FORBIDDEN,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "No such case, "
                    + "sighting, or photo of that sighting", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503", description = "File storage "
                    + "cannot issue download links", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public ResponseEntity<Void> photo(Authentication authentication, @PathVariable Long caseId,
                                      @PathVariable Long sightingId, @PathVariable Long fileId) {
        reviewService.requireSightingPhoto(authentication.getName(), caseId, sightingId, fileId, Reviewer.MODERATOR);
        SignedFileUrl url = fileAccess.reviewerFileUrl(authentication.getName(), caseId, fileId, true);
        return ResponseEntity.status(HttpStatus.FOUND).location(url.url()).cacheControl(CacheControl.noStore())
                .build();
    }
}
