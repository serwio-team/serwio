package serwio.rest.asset;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import serwio.asset.service.ServiceObjectQrCodeService;
import serwio.order.model.ServiceOrder;
import serwio.report.model.ServiceReport;
import serwio.restsupport.OrderApiFixture;

import static org.hamcrest.Matchers.contains;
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
                    .andExpect(jsonPath("$.qrCode.generated").value(false))
                    .andExpect(jsonPath("$.orderHistory[*].id", contains(orderId.toString())))
                    .andExpect(jsonPath("$.finalReports").isEmpty());
        }
    }

    @Test
    void filtersOrderHistoryAndFinalReportsByObjectAndOrderAccess() throws Exception {
        var company = login(companyA);
        var technician = login(technicianLogin);
        var assignment = body(0, List.of(), List.of(t1.getId()), t1.getId());
        put(company, assignment).andExpect(status().isOk());
        var current = orders.findById(orderId).orElseThrow();
        var draft = createReport(current, "Diagnoza robocza", null);

        var visible = newOrder(firmA, "NEW", serviceObject);
        put(company, assignment, visible.getId()).andExpect(status().isOk());
        closeHistoricalOrder(visible, 2);
        var visibleReport = createReport(visible, "Wymieniony filtr", now().minusDays(1));

        var companyOnly = newOrder(firmA, "NEW", serviceObject);
        closeHistoricalOrder(companyOnly, 3);
        var companyReport = createReport(companyOnly, "Naprawa przewodu", now().minusHours(2));
        var foreignOrder = newOrder(firmB, "NEW", serviceObject);
        closeHistoricalOrder(foreignOrder, 4);
        createReport(foreignOrder, "Raport innej firmy", now().minusHours(1));

        var otherDevice = objectAtNewLocation(owners.findByUserId(owner.getId()).orElseThrow(), "Drugie urządzenie");
        var unrelatedOrder = newOrder(firmA, "NEW", otherDevice);
        closeHistoricalOrder(unrelatedOrder, 5);
        createReport(unrelatedOrder, "Raport innego urządzenia", now().minusHours(3));

        mvc.perform(get(orderPath(orderId) + "/report").session(technician))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(draft.getId().toString()));
        mvc.perform(get(panelPath(serviceObject.getId())).session(technician))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentOrder.id").value(orderId.toString()))
                .andExpect(jsonPath("$.orderHistory[*].id", contains(visible.getId().toString())))
                .andExpect(jsonPath("$.finalReports[*].id", contains(visibleReport.getId().toString())))
                .andExpect(jsonPath("$.finalReports[0].serviceOrderId").value(visible.getId().toString()))
                .andExpect(jsonPath("$.finalReports[0].diagnosis").value("Wymieniony filtr"))
                .andExpect(jsonPath("$.finalReports[0].finalizedAt").isString());
        mvc.perform(get(panelPath(serviceObject.getId())).session(company))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderHistory[*].id", contains(
                        visible.getId().toString(), companyOnly.getId().toString())))
                .andExpect(jsonPath("$.finalReports[*].id", contains(
                        companyReport.getId().toString(), visibleReport.getId().toString())));
    }

    private void closeHistoricalOrder(ServiceOrder order, int ageInDays) {
        jdbc.update("update service_order set current_status = 'CLOSED', created_at = ?, closed_at = ? where id = ?",
                now().minusDays(ageInDays), now().plusSeconds(1), order.getId());
    }

    private ServiceReport createReport(ServiceOrder order, String diagnosis, OffsetDateTime finalizedAt) {
        var report = new ServiceReport();
        report.setServiceOrder(order);
        report.setAuthorTechnician(t1);
        report.setActionsDone("Przegląd urządzenia");
        report.setDiagnosis(diagnosis);
        report.setResolution("Urządzenie działa prawidłowo");
        report.setCreatedAt(finalizedAt == null ? now() : finalizedAt.minusMinutes(1));
        report.setFinalizedAt(finalizedAt);
        return reports.saveAndFlush(report);
    }

    private static String panelPath(UUID objectId) {
        return "/api/service-objects/" + objectId + "/panel";
    }
}
