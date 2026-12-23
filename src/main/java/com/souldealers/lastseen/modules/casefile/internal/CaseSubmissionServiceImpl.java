package com.souldealers.lastseen.modules.casefile.internal;

import com.souldealers.lastseen.modules.casefile.CaseFileAttachmentService;
import com.souldealers.lastseen.modules.casefile.CaseSubmissionRequest;
import com.souldealers.lastseen.modules.casefile.CaseSubmissionResponse;
import com.souldealers.lastseen.modules.casefile.CaseSubmissionService;
import com.souldealers.lastseen.modules.casefile.CaseSubmittedEvent;
import com.souldealers.lastseen.modules.casefile.ConsentType;
import com.souldealers.lastseen.modules.casefile.ReviewStatus;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseConsent;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseRecord;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseSensitiveDetails;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseConsentRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseSensitiveDetailsRepository;
import com.souldealers.lastseen.shared.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
@Validated
public class CaseSubmissionServiceImpl implements CaseSubmissionService {
    private final CaseRecordRepository caseRepository;
    private final CaseSensitiveDetailsRepository sensitiveRepository;
    private final CaseConsentRepository consentRepository;
    private final CaseFileAttachmentService attachmentService;
    private final ConsentProperties consentProperties;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    @Override
    public CaseSubmissionResponse submit(Long reporterId, CaseSubmissionRequest request) {
        String consentVersion = consentProperties.getSensitiveDataVersion();
        if (!consentVersion.equals(request.consent().version())) {
            throw new ValidationException("Consent version is outdated");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        CaseRecord record = caseRepository.save(CaseRecord.builder().reporterId(reporterId)
                .fullName(request.fullName()).age(request.age()).gender(request.gender())
                .lastSeenDate(request.lastSeenDate()).region(request.region())
                .lastSeenLocation(request.lastSeenLocation()).physicalDescription(request.physicalDescription())
                .clothing(request.clothing()).circumstances(request.circumstances())
                .publicContactNumber(request.publicContactNumber())
                .additionalContactNumbers(request.additionalContactNumbers() == null
                        ? List.of() : List.copyOf(request.additionalContactNumbers()))
                .reviewStatus(ReviewStatus.SUBMITTED)
                .caseStatus(null).priorityMinor(request.age() < 18).duplicateFlag(false).submittedAt(now).build());

        CaseSubmissionRequest.SensitiveDetailsInput sensitive = request.sensitiveDetails();
        sensitiveRepository.save(CaseSensitiveDetails.builder().caseRecord(record)
                .reporterRelationship(sensitive.reporterRelationship()).medicalConditions(sensitive.medicalConditions())
                .knownAssociates(sensitive.knownAssociates()).vehicleInfo(sensitive.vehicleInfo())
                .socialMediaHandles(sensitive.socialMediaHandles()).build());
        consentRepository.save(CaseConsent.builder().caseId(record.getId()).userId(reporterId)
                .consentType(ConsentType.SENSITIVE_DATA_COLLECTION).consentVersion(consentVersion)
                .source(request.consent().source()).acceptedAt(now).build());

        attachmentService.attachSubmission(record.getId(), reporterId, request.reportFileIds(), request.photoFileIds());
        events.publishEvent(new CaseSubmittedEvent(record.getId()));
        return new CaseSubmissionResponse(record.getId(), record.getReviewStatus(), record.getSubmittedAt());
    }
}
