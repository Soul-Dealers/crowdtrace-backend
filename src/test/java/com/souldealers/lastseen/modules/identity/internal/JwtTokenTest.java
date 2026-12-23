package com.souldealers.lastseen.modules.identity.internal;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@Tag("fast")
class JwtTokenTest {

    private final ApplicationContextRunner app = new ApplicationContextRunner()
            .withBean(JwtServiceImpl.class)
            .withPropertyValues("secret-key=" + Base64.getEncoder().encodeToString(new byte[48]));

    private final UserDetails user = User.withUsername("a@example.com")
            .password("ignored").authorities("ROLE_REGISTERED_USER").build();

    @Test
    void signingInLastsThirtyDaysByDefault() {
        app.run(context -> {
            JwtServiceImpl jwt = context.getBean(JwtServiceImpl.class);

            assertThat(jwt.extractExpiration(jwt.generateToken(user)).toInstant())
                    .isCloseTo(Instant.now().plus(Duration.ofDays(30)), within(Duration.ofMinutes(1)));
        });
    }

    /** Logout revokes a token by its hash, so two sign-ins in the same second must not share one. */
    @Test
    void everySignInGetsItsOwnToken() {
        app.run(context -> {
            JwtServiceImpl jwt = context.getBean(JwtServiceImpl.class);

            assertThat(Stream.generate(() -> jwt.generateToken(user)).limit(20)).doesNotHaveDuplicates();
        });
    }
}
