package serwio.asset;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import serwio.asset.service.ServiceObjectQrCodeService;
import serwio.testsupport.OrderApiFixture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DevicePanelApiTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeService qrCodes;

    @Test
    void showsTheDeviceLocationQrStatusAndMostRecentVisibleOpenOrder() throws Exception {
        jdbc.update("update service_object set manufacturer = ?, model = ?, serial_number = ? where id = ?",
                "Daikin", "Sensira", "DEMO-123", serviceObject.getId());
        new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
            var object = objects.findForUpdateByIdAndActiveTrueAndLocationAssetOwnerUserId(serviceObject.getId(),
                    owner.getId()).orElseThrow();
            qrCodes.ensureActiveCode(object, owner, now());
        });
        jdbc.update("update service_order set created_at = ? where id = ?", now().minusDays(2), orderId);
        var current = newOrder(firmA, "IN_PROGRESS", serviceObject);
        var newerForeign = newOrder(firmB, "NEW", serviceObject);
        jdbc.update("update service_order set created_at = ? where id = ?", now().plusDays(1), newerForeign.getId());

        mvc.perform(get(panelPath(serviceObject.getId())).session(login(companyA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(serviceObject.getId().toString()))
                .andExpect(jsonPath("$.name").value("Klimatyzator"))
                .andExpect(jsonPath("$.type").value("AC"))
                .andExpect(jsonPath("$.manufacturer").value("Daikin"))
                .andExpect(jsonPath("$.model").value("Sensira"))
                .andExpect(jsonPath("$.serialNumber").value("DEMO-123"))
                .andExpect(jsonPath("$.location.id").value(serviceObject.getLocation().getId().toString()))
                .andExpect(jsonPath("$.location.name").value("Lokalizacja"))
                .andExpect(jsonPath("$.location.addressLine").value("Testowa 1"))
                .andExpect(jsonPath("$.location.city").value("Warszawa"))
                .andExpect(jsonPath("$.location.timezone").value("Europe/Warsaw"))
                .andExpect(jsonPath("$.qrCode.generated").value(true))
                .andExpect(jsonPath("$.qrCode.confirmed").value(false))
                .andExpect(jsonPath("$.currentOrder.id").value(current.getId().toString()))
                .andExpect(jsonPath("$.currentOrder.currentStatus").value("IN_PROGRESS"));
    }

    @Test
    void requiresAnAuthorizedCompanyOrTechnicianAndKeepsTheOwnersOwnView() throws Exception {
        var path = panelPath(serviceObject.getId());
        var company = login(companyA);
        var technician = login(technicianLogin);
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).session(login(companyB))).andExpect(status().isNotFound());
        mvc.perform(get(path).session(technician)).andExpect(status().isNotFound());
        mvc.perform(get(panelPath(UUID.randomUUID())).session(company)).andExpect(status().isNotFound());

        var ownerSession = login(owner);
        mvc.perform(get(path).session(ownerSession)).andExpect(status().isForbidden());
        mvc.perform(get("/api/service-objects/" + serviceObject.getId()).session(ownerSession))
                .andExpect(status().isOk());

        put(company, body(0, List.of(a1.getId()), List.of(), t1.getId())).andExpect(status().isOk());
        mvc.perform(get(path).session(technician))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentOrder.id").value(orderId.toString()));
        mvc.perform(get(path).session(login(t2.getUser()))).andExpect(status().isNotFound());
        jdbc.update("update service_object set active = false where id = ?", serviceObject.getId());
        mvc.perform(get(path).session(company)).andExpect(status().isNotFound());
    }

    @Test
    void showsThePanelWithoutACurrentOrderToAFormerAssigneeWithHistoricalAccess() throws Exception {
        var company = login(companyA);
        put(company, body(0, List.of(), List.of(t1.getId()), t1.getId())).andExpect(status().isOk());
        orderAction(orderId, "cancel", company).andExpect(status().isOk());

        for (var reader : List.of(company, login(technicianLogin))) {
            mvc.perform(get(panelPath(serviceObject.getId())).session(reader))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentOrder").doesNotExist())
                    .andExpect(jsonPath("$.qrCode.generated").value(false));
        }
    }

    private static String panelPath(UUID objectId) {
        return "/api/service-objects/" + objectId + "/panel";
    }
}
