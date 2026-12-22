package com.souldealers.crowdtracebackend.modules.identity;

import com.souldealers.crowdtracebackend.modules.identity.internal.AuthService;
import com.souldealers.crowdtracebackend.shared.ApiResponse;
import com.souldealers.crowdtracebackend.shared.GenericResponseMessage;
import com.souldealers.crowdtracebackend.shared.PagedResponse;
import com.souldealers.crowdtracebackend.shared.ratelimit.RateLimit;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.*;

@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@RestController
public class AuthController {
    private final UserService userService;
    private final AuthService authService;


    @Operation(
            summary = "List users",
            description = "Returns the current paginated user projection. Requires a Super Admin JWT.",
            tags = "Identity")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "Users retrieved successfully",
            content = @Content(schema = @Schema(ref = "#/components/schemas/UserListResponse")))
    @GetMapping("/users")
    @RequiresSuperAdmin
    @SecurityRequirement(name = "bearerAuth")
    public ApiResponse<PagedResponse<UserResponse>> getUsers(@ParameterObject Pageable pageable) {
        return ApiResponse.success(
                userService.getAllUsers(pageable),
                "Users retrieved successfully");
    }

    @Operation(
            summary = "Register",
            description = "Creates a pending account and sends an email verification OTP.",
            tags = "Authentication")
    @SecurityRequirements
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Account created; verification code sent",
            content = @Content(schema = @Schema(ref = "#/components/schemas/GenericMessageApiResponse")))
    @PostMapping("/signup")
    @RateLimit("ip-signup")
    public ApiResponse<GenericResponseMessage> signUpUser(@Valid @RequestBody SignUpRequest request){
        var result = authService.signUp(request);
        return ApiResponse.success(result, result.message());
    }

    @Operation(
            summary = "Login",
            description = "Exchanges credentials for a short-lived access token",
            tags = "Authentication")
    @SecurityRequirements
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Access token issued",
            content = @Content(schema = @Schema(ref = "#/components/schemas/LoginApiResponse")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401",
            description = "Wrong email or password, or the account is not ACTIVE (unverified or deactivated). "
                    + "The response does not say which (code UNAUTHORIZED).")
    @PostMapping("/login")
    @RateLimit("ip-login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request){
        var result = authService.login(request);
        return ApiResponse.success(result, "Login successful");
    }

    @Operation(
            summary = "Verify email",
            description = "Activates a pending account with the 6-digit code emailed at sign-up. A wrong, used or "
                    + "expired code is a 400. Too many wrong codes for one email burn the outstanding code and return "
                    + "429; request a new code with resend-otp.",
            tags = "Authentication")
    @SecurityRequirements
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Email verified; the account is ACTIVE",
            content = @Content(schema = @Schema(ref = "#/components/schemas/GenericMessageApiResponse")))
    @PostMapping("/verify-otp")
    @RateLimit("ip-otp-attempt")
    public ApiResponse<GenericResponseMessage> verifyOtp(@Valid @RequestBody VerifyOtpDto request) {
        GenericResponseMessage result = authService.verifyOtp(request);
        return ApiResponse.success(result, result.message());
    }

    @Operation(
            summary = "Resend a one-time code",
            description = "Emails a new 6-digit code for type create (email verification, the default) or reset "
                    + "(password reset). Always returns the same message, whether or not the email has an account.",
            tags = "Authentication")
    @SecurityRequirements
    @PostMapping("/resend-otp")
    @RateLimit("ip-otp-send")
    public GenericResponseMessage resendOtp (@Valid @RequestBody ResendOtpRequest request){
        return authService.resendOtp(request);
    }


    @Operation(
            summary = "Request a password reset code",
            description = "Emails a 6-digit reset code. Always returns the same message, whether or not the email "
                    + "has an account.",
            tags = "Authentication")
    @SecurityRequirements
    @PostMapping("/request-password-reset")
    @RateLimit("ip-otp-send")
    public GenericResponseMessage requestPasswordReset(@Valid @RequestBody PasswordResetRequest request){
        return authService.resetPasswordRequest(request);
    }


    @Operation(
            summary = "Reset password",
            description = "Sets a new password (at least 8 characters) using the emailed reset code. A wrong, used or "
                    + "expired code is a 400. Signs the account out on every device.",
            tags = "Authentication")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Password changed.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "password and confirmPassword differ (code CONFLICT).")
    @SecurityRequirements
    @PostMapping("/reset-password")
    @RateLimit("ip-otp-attempt")
    public GenericResponseMessage resetPassword(@Valid @RequestBody PasswordReset request){
        return authService.resetPassword(request);
    }
}
