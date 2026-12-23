package com.souldealers.lastseen.modules.identity.internal;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.core.userdetails.User;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@Tag("fast")
class JwtLifetimeTest {

    @Test
    void signingInLastsThirtyDaysByDefault() {
        String key = Base64.getEncoder().encodeToString(new byte[48]);
        new ApplicationContextRunner()
                .withBean(JwtServiceImpl.class)
                .withPropertyValues("secret-key=" + key)
                .run(context -> {
                    JwtServiceImpl jwt = context.getBean(JwtServiceImpl.class);
                    String token = jwt.generateToken(User.withUsername("a@example.com")
                            .password("ignored").authorities("ROLE_REGISTERED_USER").build());

                    assertThat(jwt.extractExpiration(token).toInstant())
                            .isCloseTo(Instant.now().plus(Duration.ofDays(30)), within(Duration.ofMinutes(1)));
                });
    }
}
