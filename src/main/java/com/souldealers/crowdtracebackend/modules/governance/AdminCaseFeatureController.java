package com.souldealers.crowdtracebackend.modules.governance;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFeatureResponse;
import com.souldealers.crowdtracebackend.modules.casefile.CaseFeatureService;
import com.souldealers.crowdtracebackend.modules.casefile.FeatureCaseRequest;
import com.souldealers.crowdtracebackend.modules.identity.RequiresSuperAdmin;
import com.souldealers.crowdtracebackend.shared.ApiResponse;
import com.souldealers.crowdtracebackend.shared.GenericResponseMessage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/cases/{id}/feature")
@RequiredArgsConstructor
@RequiresSuperAdmin
@Tag(name = "Administration")
@SecurityRequirement(name = "bearerAuth")
public class AdminCaseFeatureController {
    private static final String PROBLEM = "#/components/schemas/ProblemDetail";
    private final CaseFeatureService featureService;

    @PutMapping
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Case featured or renewed", content = @Content(schema = @Schema(ref = "#/components/schemas/CaseFeatureApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Missing, blank or over-long reason", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Super Admin role required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Unknown case", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Case is not approved and missing, or all four slots are taken (the detail names the cases holding them)", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "Feature a case on the home page", description = "Features an approved missing case for "
            + "7 days, or renews its feature for 7 days from now. At most 4 cases are featured at once; renewing is "
            + "allowed when all slots are full and keeps the case's place. The reason (1–200 characters) is internal "
            + "and never shown publicly. A feature ends early when the case is unfeatured, resolved or taken down; "
            + "reopening or restoring the case does not bring it back.")
    public ApiResponse<CaseFeatureResponse> feature(Authentication authentication, @PathVariable Long id,
                                                    @Valid @RequestBody FeatureCaseRequest request) {
        return ApiResponse.success(featureService.feature(authentication.getName(), id, request),
                "Case featured successfully");
    }

    @DeleteMapping
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Case unfeatured", content = @Content(schema = @Schema(ref = "#/components/schemas/GenericMessageApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Authentication required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Super Admin role required", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Unknown case", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Case is not featured", content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "Unfeature a case", description = "Ends the case's home page feature now.")
    public ApiResponse<GenericResponseMessage> unfeature(Authentication authentication, @PathVariable Long id) {
        featureService.unfeature(authentication.getName(), id);
        return ApiResponse.success(new GenericResponseMessage("Case unfeatured"), "Case unfeatured successfully");
    }
}
