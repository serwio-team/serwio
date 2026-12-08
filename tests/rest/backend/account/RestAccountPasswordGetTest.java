package serwio.rest.account;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import serwio.restsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RestAccountPasswordGetTest extends OrderApiFixture {
    @Test
    void currentUserReturnsAuthenticatedAccount() throws Exception {
        MockHttpSession session = login(owner);

        mvc.perform(get("/api/users/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(owner.getId().toString()))
                .andExpect(jsonPath("$.email").value(owner.getEmail()))
                .andExpect(jsonPath("$.role").value("ASSET_OWNER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void passwordChangeRejectsWrongCurrentPasswordAndAcceptsValidChange() throws Exception {
        MockHttpSession session = login(owner);

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/users/me/password")
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(java.util.Map.of(
                                "currentPassword", "wrong-password",
                                "newPassword", "new-valid-password"))))
                .andExpect(status().isBadRequest());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/users/me/password")
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(java.util.Map.of(
                                "currentPassword", PASSWORD,
                                "newPassword", "new-valid-password"))))
                .andExpect(status().isNoContent());

        var updated = accounts.findById(owner.getId()).orElseThrow();
        assertThat(updated.getPasswordChangeRequired()).isFalse();
        assertThat(encoder.matches("new-valid-password", updated.getPasswordHash())).isTrue();
    }

    @Test
    void anonymousUserCannotReadOrChangeAccount() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/users/me/password")
                        .with(csrf())
                        .contentType("application/json")
                        .content("{\"currentPassword\":\"test-password-123\",\"newPassword\":\"new-valid-password\"}"))
                .andExpect(status().isUnauthorized());
    }
}
