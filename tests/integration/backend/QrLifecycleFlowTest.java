package serwio.integration.flow;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class QrLifecycleFlowTest extends HttpFlowFixture {
    @Autowired JdbcTemplate jdbc;

    @Test
    void simultaneousFirstOrdersCreateOneOrderAndOneActiveCode() throws Exception {
        var owner = api();
        owner.login("owner@example.com", COMPANY_PASSWORD);
        var secondOwner = api();
        secondOwner.login("owner@example.com", COMPANY_PASSWORD);
        var start = LocalDate.now(WARSAW).plusDays(5).atTime(9, 0).atZone(WARSAW).toOffsetDateTime();
        var objectId = createDevice(owner, start);
        var request = orderRequest(objectId, "FIRST_SERVICE");

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> owner.postResponse("/api/service-orders", request));
            var second = executor.submit(() -> secondOwner.postResponse("/api/service-orders", request));
            var results = List.of(first.get(), second.get());
            assertThat(results.stream().map(ApiResponse::status).toList()).containsExactlyInAnyOrder(201, 409);
            var conflict = results.stream().filter(result -> result.status() == 409).findFirst().orElseThrow();
            assertThat(conflict.body().path("code").asText()).isEqualTo("ORDER_TYPE_NOT_AVAILABLE");
        }

        var id = UUID.fromString(objectId);
        assertThat(jdbc.queryForObject("select count(*) from service_order where service_object_id = ?",
                Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from service_object_qr_code where service_object_id = ? and status = 'ACTIVE'",
                Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from order_status_history h join service_order o on h.service_order_id = o.id
                where o.service_object_id = ? and h.status = 'NEW'
                """, Integer.class, id)).isEqualTo(1);
        var objectPath = "/api/service-objects/" + objectId;
        var publicId = owner.get(objectPath).path("publicId").asText();
        var next = owner.post("/api/service-orders", 201, orderRequest(objectId, "REPAIR"));
        assertThat(next.path("firstOrder").asBoolean()).isFalse();
        assertThat(owner.get(objectPath).path("publicId").asText()).isEqualTo(publicId);
    }

    @Test
    void generatesScansAndReplacesTheCodeAcrossTwoOrders() throws Exception {
        when(visitClock.getZone()).thenReturn(ZoneOffset.UTC);
        when(visitClock.instant()).thenAnswer(invocation -> Instant.now());
        var users = users();
        var owner = users.owner();
        var company = users.company();
        var technician = users.technician();
        var start = LocalDate.now(WARSAW).plusDays(5).atTime(9, 0).atZone(WARSAW).toOffsetDateTime();
        var objectId = createDevice(owner, start);
        var objectPath = "/api/service-objects/" + objectId;
        var panelPath = objectPath + "/panel";
        assertThat(owner.get(objectPath).path("qrWillBeGenerated").asBoolean()).isTrue();

        assertThat(owner.get(objectPath).path("firstOrderRequired").asBoolean()).isTrue();
        var first = owner.post("/api/service-orders", 201, orderRequest(objectId, "FIRST_SERVICE"));
        var firstId = first.path("id").asText();
        var firstPath = "/api/service-orders/" + firstId;
        assertThat(first.path("firstOrder").asBoolean()).isTrue();
        assertThat(first.path("orderType").asText()).isEqualTo("FIRST_SERVICE");
        assertThat(owner.get(objectPath).path("firstOrderRequired").asBoolean()).isFalse();
        assertThat(first.path("qrCode").path("generated").asBoolean()).isTrue();
        var originalCode = owner.get(objectPath).path("publicId").asText();
        var originalPath = "/api/qr-codes/" + originalCode;
        assertThat(company.get(firstPath).path("qrLabel").path("path").asText()).isEqualTo("/o/" + originalCode);
        assertThat(owner.get(originalPath).path("target").asText()).isEqualTo("OWNER_DEVICE");
        assertThat(company.get(originalPath).path("target").asText()).isEqualTo("DEVICE_PANEL");
        api().request("GET", originalPath, 401, null, null);
        technician.request("GET", originalPath, 404, null, null);
        technician.request("GET", objectPath + "/qr-history", 404, null, null);

        assignOrder(users, firstPath);
        var firstVisit = scheduleVisit(users, firstPath, start);
        assertThat(technician.get(firstPath).path("orderType").asText()).isEqualTo("FIRST_SERVICE");
        for (var reader : List.of(owner, company, technician)) {
            assertThat(reader.get("/api/service-orders")).anySatisfy(item -> {
                assertThat(item.path("id").asText()).isEqualTo(firstId);
                assertThat(item.path("orderType").asText()).isEqualTo("FIRST_SERVICE");
            });
        }
        var scanned = technician.get(originalPath);
        assertThat(scanned.path("serviceObjectId").asText()).isEqualTo(objectId);
        assertThat(scanned.path("canConfirmApplication").asBoolean()).isTrue();
        assertThat(technician.get(panelPath).path("currentOrder").path("id").asText()).isEqualTo(firstId);
        assertThat(technician.post(originalPath + "/confirm", 200, null).path("confirmed").asBoolean()).isTrue();
        assertThat(technician.get(originalPath).path("canConfirmApplication").asBoolean()).isFalse();
        finishAndReport(users, firstPath, firstVisit, panelPath, originalPath, start);

        var request = owner.post(objectPath + "/qr-replacement-requests", 201,
                Map.of("description", "Naklejka uszkodzona po naprawie"));
        var requestId = request.path("id").asText();
        assertThat(owner.get(objectPath).path("qrReplacementRequested").asBoolean()).isTrue();

        var second = owner.post("/api/service-orders", 201, orderRequest(objectId, "INSPECTION"));
        var secondId = second.path("id").asText();
        var secondPath = "/api/service-orders/" + secondId;
        assertThat(second.path("firstOrder").asBoolean()).isFalse();
        assertThat(second.path("orderType").asText()).isEqualTo("INSPECTION");
        assertThat(company.get(secondPath).path("qrLabel").path("path").asText()).isEqualTo("/o/" + originalCode);
        assignOrder(users, secondPath);
        var details = technician.get(secondPath);
        assertThat(details.path("canReplaceQr").asBoolean()).isTrue();
        assertThat(details.path("currentStatus").asText()).isEqualTo("ASSIGNED");
        assertThat(details.path("qrReplacementRequest").path("id").asText()).isEqualTo(requestId);
        assertThat(technician.get(secondPath + "/visits").path("visits")).isEmpty();
        var technicianUserId = technician.get("/api/users/me").path("id").asText();
        var ownerUserId = owner.get("/api/users/me").path("id").asText();

        var historyPath = objectPath + "/qr-history";
        var beforeReplacement = company.get(historyPath);
        JsonNode replacement;
        JsonNode duringReplacement;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var ready = new CountDownLatch(2);
            var begin = new CountDownLatch(1);
            var read = executor.submit(() -> {
                ready.countDown();
                begin.await();
                return company.get(historyPath);
            });
            var write = executor.submit(() -> {
                ready.countDown();
                begin.await();
                return technician.post(originalPath + "/replace", 200, null);
            });
            var bothReady = ready.await(5, TimeUnit.SECONDS);
            begin.countDown();
            assertThat(bothReady).isTrue();
            duringReplacement = read.get(30, TimeUnit.SECONDS);
            replacement = write.get(30, TimeUnit.SECONDS);
        }
        var replacementCode = replacement.path("publicId").asText();
        var replacementPath = "/api/qr-codes/" + replacementCode;
        assertThat(replacementCode).isNotBlank().isNotEqualTo(originalCode);
        assertThat(technician.get(originalPath).path("status").asText()).isEqualTo("REVOKED");
        assertThat(technician.get(replacementPath).path("status").asText()).isEqualTo("ACTIVE");
        assertThat(technician.get(replacementPath).path("canConfirmApplication").asBoolean()).isFalse();
        technician.post(replacementPath + "/confirm", 404, null);
        var afterReplacement = company.get(secondPath);
        assertThat(afterReplacement.path("qrLabel").path("path").asText()).isEqualTo("/o/" + replacementCode);
        assertThat(afterReplacement.path("qrReplacementRequested").asBoolean()).isFalse();
        assertThat(afterReplacement.path("replacementQrUnconfirmed").asBoolean()).isTrue();
        var beforeConfirmation = company.get(historyPath);
        assertThat(duringReplacement).isIn(beforeReplacement, beforeConfirmation);
        assertThat(technician.get(objectPath + "/qr-history")).isEqualTo(beforeConfirmation);
        assertThat(beforeConfirmation.path("codes").path(0).path("confirmedAt").isNull()).isTrue();
        assertThat(beforeConfirmation.path("requests").path(0).path("closedAt").isString()).isTrue();

        scheduleVisit(users, secondPath, start.plusHours(3));
        assertThat(technician.get(replacementPath).path("canConfirmApplication").asBoolean()).isTrue();
        technician.post(replacementPath + "/confirm", 200, null);
        assertThat(company.get(secondPath).path("replacementQrUnconfirmed").asBoolean()).isFalse();
        var history = company.get(objectPath + "/qr-history");
        assertThat(technician.get(objectPath + "/qr-history")).isEqualTo(history);
        assertThat(history.path("codes")).hasSize(2);
        assertThat(history.path("codes").path(0).path("status").asText()).isEqualTo("ACTIVE");
        assertThat(history.path("codes").path(0).path("previousPublicId").asText()).isEqualTo(originalCode);
        assertThat(history.path("codes").path(0).path("generatedAt").isString()).isTrue();
        assertThat(history.path("codes").path(0).path("generatedByUserId").asText()).isEqualTo(technicianUserId);
        assertThat(history.path("codes").path(0).path("confirmedAt").isString()).isTrue();
        assertThat(history.path("codes").path(0).path("confirmedByUserId").asText()).isEqualTo(technicianUserId);
        assertThat(history.path("codes").path(1).path("status").asText()).isEqualTo("REVOKED");
        assertThat(history.path("codes").path(1).path("revokedAt").isString()).isTrue();
        assertThat(history.path("codes").path(1).path("revokedByUserId").asText()).isEqualTo(technicianUserId);
        assertThat(history.path("requests")).hasSize(1);
        assertThat(history.path("requests").path(0).path("requestedByUserId").asText()).isEqualTo(ownerUserId);
        assertThat(history.path("requests").path(0).path("requestedAt").isString()).isTrue();
        assertThat(history.path("requests").path(0).path("closedAt").isString()).isTrue();
        assertThat(history.path("requests").path(0).path("replacementPublicId").asText()).isEqualTo(replacementCode);
        var panel = technician.get(panelPath);
        assertThat(panel.path("currentOrder").path("id").asText()).isEqualTo(secondId);
        assertThat(panel.path("orderHistory").path(0).path("id").asText()).isEqualTo(firstId);
        assertThat(panel.path("orderHistory").path(0).path("orderType").asText()).isEqualTo("FIRST_SERVICE");
        assertThat(panel.path("finalReports").path(0).path("serviceOrderId").asText()).isEqualTo(firstId);
    }

    private Users users() throws Exception {
        var owner = api();
        owner.login("owner@example.com", COMPANY_PASSWORD);
        var company = api();
        company.login("company@example.com", COMPANY_PASSWORD);
        var suffix = UUID.randomUUID().toString();
        var branchId = company.post("/api/branches", 201, Map.of("name", "Oddział QR " + suffix)).path("id").asText();
        var email = "qr-technician-" + suffix + "@example.com";
        var technicianId = company.post("/api/technicians", 201, Map.of("email", email, "displayName", "Serwisant QR",
                "branchId", branchId, "password", TEMPORARY_PASSWORD)).path("id").asText();
        var enrollment = api();
        enrollment.login(email, TEMPORARY_PASSWORD);
        enrollment.put("/api/users/me/password", 204, Map.of("currentPassword", TEMPORARY_PASSWORD,
                "newPassword", TECHNICIAN_PASSWORD));
        var technician = api();
        technician.login(email, TECHNICIAN_PASSWORD);
        return new Users(owner, company, technician, technicianId);
    }

    private static String createDevice(Api owner, OffsetDateTime start) throws Exception {
        var locationId = owner.post("/api/locations", 201, Map.of(
                "name", "Lokalizacja QR", "addressLine", "Testowa 1", "city", "Warszawa",
                "postalCode", "00-001", "country", "PL", "timezone", WARSAW.getId())).path("id").asText();
        owner.put("/api/locations/" + locationId + "/availability", 200, Map.of("days", List.of(Map.of(
                "dayOfWeek", start.getDayOfWeek().getValue(),
                "intervals", List.of(Map.of("from", "08:00", "to", "16:00"))))));
        return owner.post("/api/service-objects", 201, Map.of("locationId", locationId,
                "name", "Klimatyzator QR", "type", "AC")).path("id").asText();
    }

    private static Map<String, String> orderRequest(String objectId, String type) {
        return Map.of("serviceObjectId", objectId, "orderType", type, "description", "Sprawdzenie klimatyzatora.");
    }

    private static void assignOrder(Users users, String orderPath) throws Exception {
        var staffing = List.of(users.technicianId());
        users.company().put(orderPath + "/assignment", 200, Map.of("expectedVersion", 0,
                "branchIds", List.of(), "technicianIds", staffing, "coordinatorTechnicianId", users.technicianId()));
    }

    private static String scheduleVisit(Users users, String orderPath, OffsetDateTime start) throws Exception {
        var staffing = List.of(users.technicianId());
        var visit = users.technician().post(orderPath + "/visits", 201,
                Map.of("technicianIds", staffing, "coordinatorTechnicianId", users.technicianId()));
        var path = orderPath + "/visits/" + visit.path("id").asText();
        var proposal = users.technician().post(path + "/proposals", 200,
                Map.of("startsAt", start.toString(), "endsAt", start.plusHours(1).toString()));
        var proposalId = proposal.path("currentProposal").path("id").asText();
        users.owner().post(path + "/proposals/" + proposalId + "/accept", 200, null);
        return path;
    }

    private void finishAndReport(Users users, String orderPath, String visitPath, String panelPath, String codePath,
                                 OffsetDateTime start)
            throws Exception {
        var technician = users.technician();
        when(visitClock.instant()).thenReturn(start.toInstant());
        technician.post(visitPath + "/start", 200, null);
        when(visitClock.instant()).thenReturn(start.plusMinutes(25).toInstant());
        technician.post(visitPath + "/complete", 200, Map.of("outcome", "COMPLETED"));
        var completed = technician.get(orderPath);
        assertThat(completed.path("currentStatus").asText()).isEqualTo("COMPLETED");
        assertThat(completed.path("canReplaceQr").asBoolean()).isFalse();
        technician.post(codePath + "/replace", 404, null);
        assertThat(technician.get(codePath).path("status").asText()).isEqualTo("ACTIVE");
        var reportPath = orderPath + "/report";
        technician.put(reportPath, 200, Map.of("actionsDone", "Czyszczenie",
                "diagnosis", "Zanieczyszczony filtr", "resolution", "Wyczyszczono filtr"));
        assertThat(technician.get(panelPath).path("finalReports")).isEmpty();
        when(visitClock.instant()).thenReturn(start.plusMinutes(30).toInstant());
        var report = technician.post(reportPath + "/finalize", 200, null);
        when(visitClock.instant()).thenReturn(start.plusMinutes(35).toInstant());
        users.company().post(orderPath + "/close", 200, null);
        assertThat(users.company().get(panelPath).path("finalReports").path(0).path("id").asText())
                .isEqualTo(report.path("id").asText());
    }

    private record Users(Api owner, Api company, Api technician, String technicianId) {}
}
