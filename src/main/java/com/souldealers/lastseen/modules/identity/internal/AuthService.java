package com.souldealers.lastseen.modules.identity.internal;

import com.souldealers.lastseen.modules.identity.*;
import com.souldealers.lastseen.shared.GenericResponseMessage;

public interface AuthService {
    GenericResponseMessage signUp(SignUpRequest signUpRequest);

    LoginResponse login(LoginRequest request);

    GenericResponseMessage logout(String authorizationHeader);

    GenericResponseMessage verifyOtp (VerifyOtpDto request);

    GenericResponseMessage resendOtp (ResendOtpRequest request);

    GenericResponseMessage resetPasswordRequest(PasswordResetRequest request);

    GenericResponseMessage resetPassword(PasswordReset request);
}
