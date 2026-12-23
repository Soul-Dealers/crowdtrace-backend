package com.souldealers.lastseen.modules.identity;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

class VerificationDtoValidationTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ValidationController()).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"verificationType\":\"POLICE\"}",
            "{\"verificationType\":\"POLICE\",\"evidenceReference\":\"my badge number\"}",
            "{\"verificationType\":\"POLICE\",\"evidenceFileId\":0}"})
    void requiresAnUploadedFile(String body) throws Exception {
        mockMvc.perform(post("/verification-validation").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @RestController
    static class ValidationController {

        @PostMapping("/verification-validation")
        void validate(@Valid @RequestBody SubmitVerificationRequest request) {
        }
    }
}
