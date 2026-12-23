package com.souldealers.lastseen.modules.community;

import com.souldealers.lastseen.modules.community.internal.SightingRateLimitGuard;
import com.souldealers.lastseen.modules.casefile.SignedFileUrl;
import com.souldealers.lastseen.modules.identity.RequiresRegisteredUser;
import com.souldealers.lastseen.modules.identity.SecurityUser;
import com.souldealers.lastseen.shared.ApiResponse;
import com.souldealers.lastseen.shared.ValidationException;
import com.souldealers.lastseen.shared.ratelimit.RateLimitDecision;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Sightings")
public class SightingController {
    private static final String PROBLEM = "#/components/schemas/ProblemDetail";

    private final SightingService sightingService;
    private final SightingReviewService reviewService;
    private final SightingRateLimitGuard rateLimitGuard;
    private final PublicSightingService publicSightingService;

    @GetMapping("/api/public/cases/{caseId}/sightings")
    @Operation(summary = "Credible sightings of a case", description = "Counts of credible sightings for each of the "
            + "last 14 days ending today (Africa/Accra), zeros included, and up to 10 recent credible sightings from the same 14 days, "
            + "newest seen date first. publicArea is null when the family hides areas. A case that is no longer "
            + "missing shows zeros and no list. Never includes who sent a sighting or what they wrote.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/PublicSightingsApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "No approved "
                    + "case with this id", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<PublicSightingsResponse> publicSightings(@PathVariable Long caseId) {
        return ApiResponse.success(publicSightingService.forCase(caseId), "Sightings retrieved successfully");
    }

    @RequiresRegisteredUser
    @PostMapping(path = "/api/user/cases/{caseId}/sightings", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send a private sighting", description = "Sends the family of an approved, still-missing case "
            + "a private sighting: when and where the caller saw the person, what they saw, and up to 3 photos "
            + "uploaded beforehand with purpose SIGHTING_PHOTO. Area and details are trimmed and must be 1-80 and "
            + "1-1000 characters. seenOn must fall between the date last seen and today (Africa/Accra). Limited to "
            + "10 per hour; a rejected request does not count.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Created",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/OwnSightingApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid body, "
                    + "dates or photos", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Not signed in",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "No such "
                    + "approved case, it was taken down, or a photo is not the caller's",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "The case is no "
                    + "longer missing", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "429", description = "Too many "
                    + "sightings sent", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<OwnSightingResponse> submit(
            @AuthenticationPrincipal SecurityUser principal,
            @PathVariable Long caseId,
            @Valid @RequestBody SubmitSightingRequest request) {
        Long userId = principal.userId();
        RateLimitDecision reservation = rateLimitGuard.check(userId);
        try {
            return ApiResponse.success(sightingService.submit(caseId, userId, request), "Sighting sent");
        } catch (ValidationException rejection) {
            rateLimitGuard.refund(userId, reservation);
            throw rejection;
        }
    }

    @RequiresRegisteredUser
    @GetMapping("/api/user/cases/{caseId}/sightings/mine")
    @Operation(summary = "List own sightings of a case", description = "The caller's own sightings of the case, "
            + "newest first. The state is RECEIVED until the family or a moderator has checked it, then HELPED or "
            + "NOT_A_MATCH, or only CHECKED while the family hides sighting areas.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/OwnSightingListApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Not signed in",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<List<OwnSightingResponse>> mine(@AuthenticationPrincipal SecurityUser principal,
                                                       @PathVariable Long caseId) {
        return ApiResponse.success(sightingService.listOwn(principal.userId(), caseId), "Sightings retrieved successfully");
    }

    @RequiresRegisteredUser
    @GetMapping("/api/user/sightings")
    @Operation(summary = "List own sightings", description = "The caller's sightings across cases, newest first, and "
            + "how many helped. Cases that are no longer public are left out, so a page can be short or empty while "
            + "hasNext is true; keep following nextCursor.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/OwnSightingsApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid size "
                    + "or cursor", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Not signed in",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<OwnSightingsResponse> allMine(@AuthenticationPrincipal SecurityUser principal,
            @RequestParam(required = false) String cursor,
            @Parameter(description = "Page size (1-50)") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(sightingService.listAllOwn(principal.userId(), cursor, size),
                "Sightings retrieved successfully");
    }

    private static final String NOT_THE_FAMILY = "No such approved case, sighting or photo, or the caller is not the "
            + "case's reporter";

    @RequiresRegisteredUser
    @GetMapping("/api/user/cases/{caseId}/sightings")
    @Operation(summary = "List the sightings of the caller's case", description = "Every sighting sent to the case "
            + "with its details, photo ids and verdict, unchecked first and then newest. Readable after the case "
            + "is resolved. Never includes who sent it.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/SightingDetailListApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Not signed in",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = NOT_THE_FAMILY,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<List<SightingDetailResponse>> forFamily(Authentication authentication,
                                                               @PathVariable Long caseId) {
        return ApiResponse.success(reviewService.listForCase(authentication.getName(), caseId, Reviewer.FAMILY),
                "Sightings retrieved successfully");
    }

    @RequiresRegisteredUser
    @PutMapping(path = "/api/user/cases/{caseId}/sightings/{sightingId}/verdict",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Mark a sighting", description = "Marks a sighting CREDIBLE or NOT_CREDIBLE. CREDIBLE needs "
            + "a publicArea of 1-60 characters, the only place shown publicly; NOT_CREDIBLE drops it. The latest "
            + "mark wins and every mark is audited. A sighting never goes back to UNCHECKED.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/SightingDetailApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "UNCHECKED, or "
                    + "CREDIBLE without a valid publicArea", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Not signed in",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = NOT_THE_FAMILY,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "The case is no "
                    + "longer missing", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<SightingDetailResponse> mark(Authentication authentication, @PathVariable Long caseId,
                                                    @PathVariable Long sightingId,
                                                    @Valid @RequestBody MarkSightingRequest request) {
        return ApiResponse.success(reviewService.mark(authentication.getName(), caseId, sightingId, request,
                Reviewer.FAMILY), "Sighting marked");
    }

    @RequiresRegisteredUser
    @GetMapping("/api/user/cases/{caseId}/sighting-settings")
    @Operation(summary = "Read the sighting settings", description = "Whether the public case hides where credible "
            + "sightings were. Readable after the case is resolved.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/SightingSettingsApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Not signed in",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = NOT_THE_FAMILY,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    public ApiResponse<SightingSettingsResponse> readSettings(Authentication authentication,
                                                              @PathVariable Long caseId) {
        return ApiResponse.success(new SightingSettingsResponse(
                reviewService.areasHidden(authentication.getName(), caseId, Reviewer.FAMILY)),
                "Sighting settings retrieved successfully");
    }

    @RequiresRegisteredUser
    @PutMapping(path = "/api/user/cases/{caseId}/sighting-settings", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Hide or show sighting areas publicly", description = "With areasHidden true the public case "
            + "shows that credible sightings exist but not where. Audited.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "Saved"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Not signed in",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = NOT_THE_FAMILY,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "The case is no "
                    + "longer missing", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public void settings(Authentication authentication, @PathVariable Long caseId,
                         @Valid @RequestBody SightingSettingsRequest request) {
        reviewService.setAreasHidden(authentication.getName(), caseId, request.areasHidden(), Reviewer.FAMILY);
    }

    @RequiresRegisteredUser
    @GetMapping("/api/user/cases/{caseId}/sightings/{sightingId}/photos/{fileId}/url")
    @Operation(summary = "Get a link to a sighting photo", description = "Returns a signed inline link to a photo of "
            + "that sighting, valid for one minute. Sighting photos are private and never served on the public photo "
            + "path. Responses are not cacheable.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/SignedFileUrlApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Not signed in",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = NOT_THE_FAMILY,
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503", description = "File storage "
                    + "cannot issue download links", content = @Content(mediaType = "application/problem+json",
                    schema = @Schema(ref = PROBLEM)))})
    public ResponseEntity<ApiResponse<SignedFileUrl>> photoUrl(Authentication authentication,
            @PathVariable Long caseId, @PathVariable Long sightingId, @PathVariable Long fileId) {
        SignedFileUrl url = reviewService.photoUrl(authentication.getName(), caseId, sightingId, fileId,
                Reviewer.FAMILY);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(url, "Photo link issued"));
    }
}
