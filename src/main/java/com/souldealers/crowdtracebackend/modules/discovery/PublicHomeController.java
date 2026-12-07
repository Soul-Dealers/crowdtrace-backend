package com.souldealers.crowdtracebackend.modules.discovery;

import com.souldealers.crowdtracebackend.modules.casefile.HomeCasesService;
import com.souldealers.crowdtracebackend.modules.casefile.PublicHomeResponse;
import com.souldealers.crowdtracebackend.shared.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(name = "Public Cases")
public class PublicHomeController {
    private static final String PROBLEM = "#/components/schemas/ProblemDetail";

    private final HomeCasesService homeCasesService;

    @GetMapping("/api/public/home")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "OK",
                    content = @Content(schema = @Schema(ref = "#/components/schemas/PublicHomeApiResponse"))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Unexpected failure",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(ref = PROBLEM)))})
    @Operation(summary = "Get the home page cases", description = "Approved cases for the home page, in four "
            + "sections with no case in more than one. featured: up to 4 cases a Super Admin featured, newest "
            + "first. recentlyMissing: 6 open cases by last-seen date descending, then approval time, then id. "
            + "stillMissing: up to 6 open cases from today's rotation (UTC), picked once a day by longest time "
            + "since their last rotation, never-rotated first; cases that stop being open drop out until the next "
            + "day. recentlyFoundSafe: 4 found-safe cases, most recently resolved first. openCount and "
            + "foundSafeCount are exact counts of approved missing and found-safe cases.")
    public ApiResponse<PublicHomeResponse> home() {
        return ApiResponse.success(homeCasesService.getHome(), "Home page cases retrieved successfully");
    }
}
