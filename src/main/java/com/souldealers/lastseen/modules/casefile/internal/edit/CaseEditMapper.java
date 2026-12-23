package com.souldealers.lastseen.modules.casefile.internal.edit;

import com.souldealers.lastseen.modules.casefile.CaseEditResponse;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseEdit;

public final class CaseEditMapper {
    private CaseEditMapper() { }

    public static CaseEditResponse toResponse(CaseEdit e) {
        return new CaseEditResponse(e.getId(), e.getStatus(), e.getFullName(), e.getAge(), e.getGender(),
                e.getLastSeenDate(), e.getRegion(), e.getLastSeenLocation(), e.getPhysicalDescription(),
                e.getClothing(), e.getCircumstances(), e.getPublicContactNumber(), e.getAdditionalContactNumbers(),
                e.getPhotoIds(), e.getNote(), e.getSubmittedAt(), e.getVersion());
    }
}
