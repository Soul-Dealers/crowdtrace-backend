package com.souldealers.lastseen.modules.identity;

import java.util.List;
import java.util.UUID;

/** One user for a Super Admin, with every verification request they made, newest first. */
public record AdminUserDetailResponse(AdminUserResponse user, UUID avatarSeed, VerificationType badgeType,
                                      List<AdminVerificationRequestResponse> verificationRequests) {
}
