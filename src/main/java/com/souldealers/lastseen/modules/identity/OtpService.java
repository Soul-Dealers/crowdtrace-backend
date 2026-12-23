package com.souldealers.lastseen.modules.identity;


import com.souldealers.lastseen.shared.OtpType;

public interface OtpService {

     String generateOtp(String email, OtpType type);

     boolean consumeOtp(String otpCode, String email, OtpType type);

}
