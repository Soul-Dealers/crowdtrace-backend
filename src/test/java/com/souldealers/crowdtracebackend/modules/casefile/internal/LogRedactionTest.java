package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.shared.OtpType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CT-038: with the application's DEBUG logging on, the main auth and case flows log no email address, password,
 * one-time code, JWT or sensitive case detail.
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "logging.level.com.souldealers=DEBUG")
class LogRedactionTest extends CaseSubmissionEndpointSupport {
    private static final String PASSWORD = "Sentinel-Passw0rd!";
    private static final String NEW_PASSWORD = "Sentinel-Renewed-Passw0rd!";

    @Test
    void authAndCaseFlowsLogNoSecretsOrPersonalData(CapturedOutput output) throws Exception {
        String email = "leak.sentinel." + UUID.randomUUID().toString().substring(0, 8) + "@example.com";

        json("/api/v1/auth/signup", "{\"email\":\"" + email + "\",\"displayName\":\"Sentinel\",\"password\":\""
                + PASSWORD + "\"}");
        String signupCode = codeSentTo(email, OtpType.CREATE);
        json("/api/v1/auth/verify-otp", "{\"email\":\"" + email + "\",\"code\":\"" + signupCode + "\"}");
        String login = json("/api/v1/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}");
        String jwt = mapper.readTree(login).path("data").path("token").asText();
        json("/api/v1/auth/request-password-reset", "{\"email\":\"" + email + "\"}");
        String resetCode = codeSentTo(email, OtpType.RESET);
        json("/api/v1/auth/reset-password", "{\"email\":\"" + email + "\",\"password\":\"" + NEW_PASSWORD
                + "\",\"confirmPassword\":\"" + NEW_PASSWORD + "\",\"code\":\"" + resetCode + "\"}");
        submit(validRequest()).andExpect(status().isCreated());

        String logs = output.getAll();
        assertThat(jwt).as("login returned a token").isNotBlank();
        assertThat(logs).as("the flows logged something").contains("DEBUG");
        assertThat(logs).doesNotContain(email, PASSWORD, NEW_PASSWORD, jwt, token,
                "Requires daily medication", "Neighbour", "@ama.example");
        for (String code : List.of(signupCode, resetCode)) {
            assertThat(Pattern.compile("\\b" + code + "\\b").matcher(logs).find()).as("one-time code in logs").isFalse();
        }
    }

    private String json(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
    }

    private String codeSentTo(String email, OtpType type) {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(notificationService, atLeastOnce()).sendOtpEmail(eq(email), code.capture(), anyString(), eq(type));
        clearInvocations(notificationService);
        return code.getValue();
    }
}
