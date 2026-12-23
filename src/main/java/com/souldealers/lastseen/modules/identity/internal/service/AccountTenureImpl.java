package com.souldealers.lastseen.modules.identity.internal.service;

import com.souldealers.lastseen.modules.identity.AccountTenure;
import com.souldealers.lastseen.modules.identity.internal.model.User;
import com.souldealers.lastseen.modules.identity.internal.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
class AccountTenureImpl implements AccountTenure {

    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public Map<Long, LocalDate> memberSince(Collection<Long> userIds) {
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, user -> user.getCreatedAt().toLocalDate()));
    }
}
