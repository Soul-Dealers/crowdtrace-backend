package com.souldealers.lastseen.modules.identity;

import com.souldealers.lastseen.shared.PagedResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface VerificationService {
    VerificationRequestResponse submit(String actorEmail, SubmitVerificationRequest request);

    List<VerificationRequestResponse> getOwnRequests(String actorEmail);

    PagedResponse<AdminVerificationRequestResponse> getQueue(VerificationStatus status, Pageable pageable);

    /** The uploaded evidence of a request; not found when the request has written evidence only. */
    @RequiresModerator
    long evidenceFileId(Long requestId);

    AdminVerificationRequestResponse approve(String actorEmail, Long requestId,
                                             VerificationDecisionRequest decision);

    AdminVerificationRequestResponse reject(String actorEmail, Long requestId,
                                            VerificationDecisionRequest decision);

    AdminVerificationRequestResponse revoke(String actorEmail, Long requestId,
                                            VerificationDecisionRequest decision);

    AdminVerificationRequestResponse grant(String actorEmail, GrantVerificationRequest request);
}
