package com.souldealers.lastseen.modules.identity;

import com.souldealers.lastseen.modules.identity.internal.model.User;
import com.souldealers.lastseen.modules.identity.internal.repository.UserRepository;
import com.souldealers.lastseen.shared.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminUserDetailTest extends AdminUserPostgresTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository users;
    @Autowired private JwtService jwt;
    @Autowired private JdbcTemplate jdbc;
    private AdminUserFixtures fixtures;
    private String admin;

    @BeforeEach
    void setUp() {
        fixtures = new AdminUserFixtures(users, jwt, "x");
        admin = fixtures.token(fixtures.save(UserRoles.SUPER_ADMIN));
    }

    @Test
    void showsTheAccountItsBadgeAndOnlyItsOwnRequestsNewestFirst() throws Exception {
        User holder = fixtures.save(UserRoles.REGISTERED_USER);
        jdbc.update("UPDATE users SET badge_type = 'NGO' WHERE id = ?", holder.getId());
        request(holder, "POLICE", "REJECTED", "2026-10-01 10:00:00");
        request(holder, "NGO", "APPROVED", "2026-10-02 10:00:00");
        request(fixtures.save(UserRoles.REGISTERED_USER), "NGO", "PENDING", "2026-10-03 10:00:00");

        open(holder.getId(), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.email").value(holder.getEmail()))
                .andExpect(jsonPath("$.data.badgeType").value("NGO"))
                .andExpect(jsonPath("$.data.verificationRequests.length()").value(2))
                .andExpect(jsonPath("$.data.verificationRequests[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.data.verificationRequests[1].status").value("REJECTED"));
    }

    @Test
    void anUnknownUserIsNotFoundAndModeratorsAreRefused() throws Exception {
        open(Long.MAX_VALUE, admin).andExpect(status().isNotFound());
        User moderator = fixtures.save(UserRoles.MODERATOR);
        open(moderator.getId(), fixtures.token(moderator)).andExpect(status().isForbidden());
    }

    private ResultActions open(long id, String token) throws Exception {
        return mockMvc.perform(get("/api/v1/admin/users/{id}", id).header("Authorization", token));
    }

    private void request(User user, String type, String status, String createdAt) {
        jdbc.update("INSERT INTO verification_requests (user_id, verification_type, status, evidence_reference, "
                + "created_at) VALUES (?, ?, ?, 'written', ?::timestamp)", user.getId(), type, status, createdAt);
    }
}
