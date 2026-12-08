package serwio.rest.technician;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import serwio.restsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RestTechnicianAdministrationTest extends OrderApiFixture {
    @Test
    void companyCreatesListsGetsAndUpdatesTechnician() throws Exception {
        MockHttpSession session = login(companyA);
        var create = mvc.perform(post("/api/technicians")
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(Map.of(
                                "email", "new.technician@example.com",
                                "displayName", "  Nowy Serwisant  ",
                                "branchId", a1.getId().toString(),
                                "password", "new-password-123"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("new.technician@example.com"))
                .andExpect(jsonPath("$.displayName").value("Nowy Serwisant"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();

        UUID technicianId = UUID.fromString(mapper.readTree(create.getResponse().getContentAsString()).get("id").asText());

        mvc.perform(get("/api/technicians/" + technicianId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchName").value("A1 Warszawa"));
        mvc.perform(get("/api/technicians").session(session).param("size", "100"))
                .andExpect(status().isOk());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/technicians/" + technicianId)
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(Map.of(
                                "displayName", "Zmieniony Serwisant",
                                "branchId", a2.getId().toString(),
                                "active", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Zmieniony Serwisant"))
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/technicians/" + technicianId + "/password")
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(Map.of("password", "reset-password-123"))))
                .andExpect(status().isNoContent());

        var userId = jdbc.queryForObject(
                "select user_id from technician where id = ?",
                java.util.UUID.class,
                technicianId);
        var passwordRequired = jdbc.queryForObject(
                "select password_change_required from user_account where id = ?",
                Boolean.class,
                userId);
        var passwordHash = jdbc.queryForObject(
                "select password_hash from user_account where id = ?",
                String.class,
                userId);
        assertThat(passwordRequired).isTrue();
        assertThat(encoder.matches("reset-password-123", passwordHash)).isTrue();
    }

    @Test
    void technicianCreationRejectsDuplicateForeignBranchAndInactiveBranch() throws Exception {
        MockHttpSession session = login(companyA);

        mvc.perform(post("/api/technicians")
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(Map.of(
                                "email", technicianLogin.getEmail(),
                                "displayName", "Duplikat",
                                "branchId", a1.getId().toString(),
                                "password", "new-password-123"))))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/technicians")
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(Map.of(
                                "email", "foreign@example.com",
                                "displayName", "Obca firma",
                                "branchId", b1.getId().toString(),
                                "password", "new-password-123"))))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/technicians")
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(Map.of(
                                "email", "inactive@example.com",
                                "displayName", "Nieaktywny oddzial",
                                "branchId", aInactive.getId().toString(),
                                "password", "new-password-123"))))
                .andExpect(status().isConflict());
    }

    @Test
    void wrongRoleAndForeignCompanyCannotUseTechnicianEndpoints() throws Exception {
        MockHttpSession ownerSession = login(owner);
        MockHttpSession foreignCompany = login(companyB);

        mvc.perform(get("/api/technicians").session(ownerSession))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/technicians/" + t1.getId()).session(foreignCompany))
                .andExpect(status().isNotFound());
    }
}
