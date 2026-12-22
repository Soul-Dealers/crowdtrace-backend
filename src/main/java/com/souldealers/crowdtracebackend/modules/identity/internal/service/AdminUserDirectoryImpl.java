package com.souldealers.crowdtracebackend.modules.identity.internal.service;

import com.souldealers.crowdtracebackend.modules.identity.AdminUserDirectory;
import com.souldealers.crowdtracebackend.modules.identity.internal.model.User;
import com.souldealers.crowdtracebackend.modules.identity.internal.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class AdminUserDirectoryImpl implements AdminUserDirectory {
    private final UserRepository userRepository;

    @Override
    public OptionalLong idByEmail(String email) {
        if (email == null || email.isBlank()) {
            return OptionalLong.empty();
        }
        // Emails are stored trimmed and lower-cased at sign-up (AuthServiceImpl).
        return userRepository.findByEmail(email.strip().toLowerCase(Locale.ROOT))
                .map(user -> OptionalLong.of(user.getId())).orElse(OptionalLong.empty());
    }

    @Override
    public Map<Long, String> emailsByIds(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream().collect(Collectors.toMap(User::getId, User::getEmail));
    }
}
