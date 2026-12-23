package com.souldealers.lastseen.modules.casefile.internal;

import com.souldealers.lastseen.modules.casefile.CaseViewService;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseViewRepository;
import com.souldealers.lastseen.shared.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.souldealers.lastseen.shared.CustomMessages.CASE_NOT_FOUND;

@Service
@RequiredArgsConstructor
public class CaseViewServiceImpl implements CaseViewService {
    private final CaseViewRepository viewRepository;

    @Override
    @Transactional
    public void recordView(Long caseId) {
        if (viewRepository.incrementIfPublic(caseId) == 0) {
            throw new NotFoundException(CASE_NOT_FOUND);
        }
    }
}
