package com.souldealers.lastseen.modules.casefile;

import com.souldealers.lastseen.modules.identity.RequiresRegisteredUser;
import com.souldealers.lastseen.shared.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A reporter editing their own case and looking at its photos before the public can. */
@RestController
@RequestMapping("/api/user/cases/{id}")
@RequiredArgsConstructor
@RequiresRegisteredUser
@Tag(name = "Case Submission")
@SecurityRequirement(name = "bearerAuth")
public class CaseEditController {
    private static final String PROBLEM = "#/components/schemas/ProblemDetail";
    private final CaseEditService editService;
    private final CaseFileAccessService fileAccess;

    @PutMapping("/details")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Saved, or waiting for a moderator", content = @Content(schema = @Schema(ref = "#/components/schemas/ReporterCaseApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Invalid request, or nothing changed", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Registered-user role required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Unknown or foreign case, or unavailable upload", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Stale version, or a rejected or taken-down case", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "Edit a case", description = "Replaces the public details and photos. Send every value and "
            + "every photo to keep. Before approval the change applies at once. On an approved case it waits for a "
            + "moderator as edit, and the public keeps seeing the approved version; saving again replaces the "
            + "waiting edit, and saving the approved values withdraws it.")
    public ApiResponse<ReporterCaseResponse> edit(Authentication authentication, @PathVariable Long id,
                                                  @Valid @RequestBody EditCaseRequest request) {
        return ApiResponse.success(editService.edit(authentication.getName(), id, request), "Case saved");
    }

    @GetMapping("/photos/{fileId}/url")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK", content = @Content(schema = @Schema(ref = "#/components/schemas/SignedFileUrlApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Registered-user role required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Not a photo of the caller's case", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503", description = "File storage cannot issue links", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "Get a link to a photo of your own case", description = "Returns a signed inline link, valid "
            + "for five minutes, to a photo on the case or in its waiting edit, before or after approval.")
    public ResponseEntity<ApiResponse<SignedFileUrl>> photoUrl(Authentication authentication, @PathVariable Long id,
                                                               @PathVariable Long fileId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(
                fileAccess.ownPhotoUrl(authentication.getName(), id, fileId), "Photo link issued"));
    }
}
