package serwio.rest.security;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import serwio.restsupport.OrderApiFixture;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RestSecurityRequestValidationErrorsTest extends OrderApiFixture {
    @Test
    void protectedMutationRequiresCsrfTokenEvenForAuthenticatedUser() throws Exception {
        MockHttpSession session = login(owner);
        var location = Map.of(
                "name", "Lokalizacja",
                "addressLine", "Testowa 1",
                "city", "Warszawa",
                "postalCode", "00-001",
                "country", "PL",
                "timezone", "Europe/Warsaw");

        mvc.perform(post("/api/locations")
                        .session(session)
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(location)))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/locations")
                        .session(session)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(location)))
                .andExpect(status().isCreated());
    }

    @Test
    void invalidPaginationAndUuidAreReportedAsBadRequests() throws Exception {
        MockHttpSession session = login(owner);

        mvc.perform(get("/api/locations").session(session).param("page", "-1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/locations").session(session).param("size", "101"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/locations/not-a-uuid").session(session))
                .andExpect(status().isBadRequest());
    }

    @Test
    void validationNotFoundAndConflictUseProblemDetailsWithFieldErrorsAndCodes() throws Exception {
        MockHttpSession ownerSession = login(owner);
        var invalid = Map.of(
                "name", "Lokalizacja",
                "addressLine", "Testowa 1",
                "city", "Warszawa",
                "postalCode", "00-001",
                "country", "pl",
                "timezone", "Europe/DoesNotExist");

        mvc.perform(post("/api/locations")
                        .session(ownerSession)
                        .with(csrf())
                        .contentType("application/json")
                        .content(mapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Popraw nieprawidłowe pola żądania."))
                .andExpect(jsonPath("$.instance").value("/api/locations"))
                .andExpect(jsonPath("$.errors.country").isArray())
                .andExpect(jsonPath("$.errors.timezone").isArray());

        mvc.perform(get("/api/locations/" + java.util.UUID.randomUUID()).session(ownerSession))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").isString());

        orderAction(orderId, "close", login(companyA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_STATE"))
                .andExpect(jsonPath("$.detail").isString());
    }
}
