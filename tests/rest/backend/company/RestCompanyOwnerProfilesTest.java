package serwio.rest.company;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import serwio.restsupport.OrderApiFixture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RestCompanyOwnerProfilesTest extends OrderApiFixture {
    @Test
    void companyAndOwnerCanReadTheirProfilesAndCompanySummary() throws Exception {
        MockHttpSession companySession = login(companyA);
        MockHttpSession ownerSession = login(owner);

        mvc.perform(get("/api/companies/me").session(companySession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firmA.getId().toString()))
                .andExpect(jsonPath("$.name").value(firmA.getName()));

        mvc.perform(get("/api/companies/me/summary").session(companySession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeBranchCount").value(2))
                .andExpect(jsonPath("$.inactiveBranchCount").value(1));

        mvc.perform(get("/api/owners/me").session(ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(owner.getId().toString()));

        mvc.perform(get("/api/technicians/me").session(login(technicianLogin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(technicianLogin.getId().toString()))
                .andExpect(jsonPath("$.branchId").value(a1.getId().toString()));
    }

    @Test
    void profilesRejectWrongRoleAndAnonymousAccess() throws Exception {
        MockHttpSession ownerSession = login(owner);
        MockHttpSession technicianSession = login(technicianLogin);

        mvc.perform(get("/api/companies/me").session(ownerSession))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/owners/me").session(technicianSession))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/technicians/me"))
                .andExpect(status().isUnauthorized());
    }
}
