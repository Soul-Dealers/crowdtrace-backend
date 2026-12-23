package com.souldealers.lastseen.modules.governance;

import com.souldealers.lastseen.modules.casefile.CaseFileAccessService;
import com.souldealers.lastseen.modules.casefile.SignedFileUrl;
import com.souldealers.lastseen.modules.identity.RequiresModerator;
import com.souldealers.lastseen.modules.identity.VerificationService;
import com.souldealers.lastseen.shared.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/verification-requests/{id}/evidence")
@Tag(name = "Administration")
@SecurityRequirement(name = "bearerAuth")
public class VerificationEvidenceController {
    private static final String PROBLEM = "#/components/schemas/ProblemDetail";
    private final VerificationService verifications;
    private final CaseFileAccessService fileAccess;

    @GetMapping("/url")
    @RequiresModerator
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK", content = @Content(schema = @Schema(ref = "#/components/schemas/SignedFileUrlApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Moderator role required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Unknown request, or it has no uploaded evidence", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503", description = "File storage cannot issue download links", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "Get a download link for verification evidence", description = "Returns a signed URL for "
            + "the applicant's uploaded file, valid for one minute. Downloads as an attachment unless inline=true, "
            + "which signs the link for in-app preview. Each link issued is recorded in the audit log. Responses "
            + "are not cacheable.")
    public ResponseEntity<ApiResponse<SignedFileUrl>> evidenceUrl(Authentication authentication,
            @PathVariable Long id, @RequestParam(defaultValue = "false") boolean inline) {
        SignedFileUrl url = fileAccess.verificationEvidenceUrl(authentication.getName(), id,
                verifications.evidenceFileId(id), inline);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success(url, "Download link issued"));
    }
}
