package serwio.integration.flow;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

class ServiceOrderFlowTest extends HttpFlowFixture {

    @Autowired JdbcTemplate jdbc;
    @Autowired @Qualifier("seedDemoLocation") CommandLineRunner seedDemoLocation;

    @Test
    void seedingAgainKeepsExistingRecordsAndRepairsAnOldDemoLogin() throws Exception {
        var ownerCount = jdbc.queryForObject("select count(*) from asset_owner", Long.class);
        var branchCount = jdbc.queryForObject("select count(*) from service_branch", Long.class);
        var objectCount = jdbc.queryForObject("select count(*) from service_object", Long.class);
        var technicianCount = jdbc.queryForObject("select count(*) from technician", Long.class);
        assertThat(jdbc.update("update user_account set password_hash = ? where email = ?",
                "!seed-account-without-login", "technician@example.com")).isEqualTo(1);
        seedDemoLocation.run();
        assertThat(jdbc.queryForObject("select count(*) from asset_owner", Long.class)).isEqualTo(ownerCount);
        assertThat(jdbc.queryForObject("select count(*) from service_branch", Long.class)).isEqualTo(branchCount);
        assertThat(jdbc.queryForObject("select count(*) from service_object", Long.class)).isEqualTo(objectCount);
        assertThat(jdbc.queryForObject("select count(*) from technician", Long.class)).isEqualTo(technicianCount);
        var technician = api();
        technician.login("technician@example.com", COMPANY_PASSWORD);
        assertThat(technician.get("/api/technicians/me").path("email").asText()).isEqualTo("technician@example.com");
    }

    @Test
    void persistsJsonAttributesAndOvernightAvailabilityThroughHttp() throws Exception {
        var owner = api();
        owner.login("owner@example.com", COMPANY_PASSWORD);
        var suffix = UUID.randomUUID().toString();
        var locationId = owner.post("/api/locations", 201, Map.of(
                "name", "Lokalizacja PostgreSQL " + suffix,
                "addressLine", "Testowa 1",
                "city", "Warszawa",
                "postalCode", "00-001",
                "country", "PL",
                "timezone", WARSAW.getId())).path("id").asText();
        var attributes = Map.of("capacity", 12, "calibration", Map.of("offset", 1.25, "unit", "C"));
        var objectId = owner.post("/api/service-objects", 201, Map.of(
                "locationId", locationId,
                "name", "Pompa " + suffix,
                "type", "HEAT_PUMP",
                "attributes", attributes)).path("id").asText();

        assertThat(owner.get("/api/service-objects/" + objectId).path("attributes"))
                .isEqualTo(mapper.valueToTree(attributes));

        var target = LocalDate.now(WARSAW).plusDays(3);
        var availabilityPath = "/api/locations/" + locationId + "/availability";
        var availability = Map.of("days", List.of(Map.of(
                "dayOfWeek", target.getDayOfWeek().getValue(),
                "intervals", List.of(Map.of("from", "22:00", "to", "02:00")))));
        owner.put(availabilityPath, 200, availability);

        assertThat(owner.get(availabilityPath).path("days"))
                .isEqualTo(mapper.valueToTree(availability.get("days")));
        assertThat(jdbc.queryForObject(
                "select count(*) from location_availability where location_id = ?",
                Integer.class,
                UUID.fromString(locationId))).isEqualTo(2);
    }

    @Test
    void concurrentHttpAcceptancesReserveOneTechnicianForOnlyOneOrder() throws Exception {
        when(visitClock.getZone()).thenReturn(ZoneOffset.UTC);
        when(visitClock.instant()).thenAnswer(invocation -> Instant.now());
        var owner = api();
        var secondOwner = api();
        var company = api();
        var technician = api();
        owner.login("owner@example.com", COMPANY_PASSWORD);
        secondOwner.login("owner@example.com", COMPANY_PASSWORD);
        company.login("company@example.com", COMPANY_PASSWORD);
        technician.login("technician@example.com", COMPANY_PASSWORD);

        var suffix = UUID.randomUUID().toString();
        var technicianProfile = technician.get("/api/technicians/me");
        var branchId = technicianProfile.path("branchId").asText();
        var technicianId = technicianProfile.path("id").asText();
        var start = LocalDate.now(WARSAW).plusDays(3).atTime(9, 0).atZone(WARSAW).toOffsetDateTime();
        var acceptPaths = new ArrayList<String>();
        for (int i = 0; i < 2; i++) {
            var locationId = owner.post("/api/locations", 201, Map.of(
                    "name", "Lokalizacja rezerwacji " + suffix + " " + i,
                    "addressLine", "Testowa " + (i + 1), "city", "Warszawa",
                    "postalCode", "00-002", "country", "PL", "timezone", WARSAW.getId())).path("id").asText();
            var objectId = owner.post("/api/service-objects", 201, Map.of(
                    "locationId", locationId, "name", "Urządzenie rezerwacji " + suffix, "type", "AC")).path("id").asText();
            owner.put("/api/locations/" + locationId + "/availability", 200, Map.of("days", List.of(Map.of(
                    "dayOfWeek", start.getDayOfWeek().getValue(),
                    "intervals", List.of(Map.of("from", "00:00", "to", "24:00"))))));
            var orderId = owner.post("/api/service-orders", 201, Map.of(
                    "serviceObjectId", objectId,
                    "orderType", "FIRST_SERVICE",
                    "description", "Weryfikacja rezerwacji " + i)).path("id").asText();
            var orderPath = "/api/service-orders/" + orderId;
            company.put(orderPath + "/assignment", 200, Map.of(
                    "expectedVersion", 0,
                    "branchIds", List.of(branchId),
                    "technicianIds", List.of(technicianId),
                    "coordinatorTechnicianId", technicianId));
            var visitId = technician.post(orderPath + "/visits", 201, Map.of(
                    "technicianIds", List.of(technicianId),
                    "coordinatorTechnicianId", technicianId)).path("id").asText();
            var visitPath = orderPath + "/visits/" + visitId;
            var proposal = technician.post(visitPath + "/proposals", 200, Map.of(
                    "startsAt", start.toString(),
                    "endsAt", start.plusHours(1).toString()));
            acceptPaths.add(visitPath + "/proposals/" + proposal.path("currentProposal").path("id").asText()
                    + "/accept");
        }

        try (var executor = Executors.newFixedThreadPool(2)) {
            List<java.util.concurrent.Callable<ApiResponse>> requests = List.of(
                    () -> owner.postResponse(acceptPaths.get(0), null),
                    () -> secondOwner.postResponse(acceptPaths.get(1), null));
            var acceptances = executor.invokeAll(requests);
            ApiResponse first = acceptances.get(0).get();
            ApiResponse second = acceptances.get(1).get();
            assertThat(new int[] {first.status(), second.status()})
                    .containsExactlyInAnyOrder(200, 409);
            var conflict = first.status() == 409 ? first : second;
            assertThat(conflict.body().path("code").asText()).isEqualTo("TECHNICIAN_TIME_CONFLICT");
        }
    }

    @ParameterizedTest(name = "Zlecenie {0} od rejestracji do zamknięcia")
    @ValueSource(strings = {"REPAIR", "INSPECTION"})
    void registersOwnerAndCompletesServiceOrderOverHttp(String orderType) throws Exception {
        when(visitClock.getZone()).thenReturn(ZoneOffset.UTC);
        when(visitClock.instant()).thenAnswer(invocation -> Instant.now());
        var suffix = UUID.randomUUID().toString();
        var ownerEmail = "owner-" + suffix + "@example.com";
        var owner = api();
        owner.post("/api/auth/register/owner", 201, Map.of("firstName", "Joanna", "lastName", "Testowa",
                "email", ownerEmail, "password", OWNER_PASSWORD, "confirmPassword", OWNER_PASSWORD));
        owner.login(ownerEmail, OWNER_PASSWORD);
        assertThat(owner.get("/api/users/me").path("role").asText()).isEqualTo("ASSET_OWNER");
        assertThat(owner.get("/api/owners/me").path("name").asText()).isEqualTo("Joanna Testowa");

        var locationId = owner.post("/api/locations", 201, Map.of("name", "Lokalizacja audytu",
                "addressLine", "Testowa 1", "city", "Warszawa", "postalCode", "00-001", "country", "PL",
                "timezone", WARSAW.getId())).path("id").asText();
        var plannedStart = LocalDate.now(WARSAW).plusDays(2).atTime(9, 0).atZone(WARSAW).toOffsetDateTime();
        var revisitStart = plannedStart.plusDays(1);
        var objectId = owner.post("/api/service-objects", 201, Map.of("locationId", locationId, "name", "Klimatyzator",
                "type", "AC", "serialNumber", suffix)).path("id").asText();
        assertThat(owner.get("/api/service-objects/" + objectId).path("locationId").asText()).isEqualTo(locationId);
        var orderRequest = Map.of("serviceObjectId", objectId, "orderType", orderType, "description", "Urządzenie nie chłodzi.");
        var firstRequest = Map.of("serviceObjectId", objectId, "orderType", "FIRST_SERVICE", "description", "Pierwsza obsługa.");
        assertThat(owner.post("/api/service-orders", 409, firstRequest).path("code").asText())
                .isEqualTo("LOCATION_AVAILABILITY_REQUIRED");
        assertThat(owner.get("/api/service-orders")).isEmpty();
        owner.put("/api/locations/" + locationId + "/availability", 200, Map.of("days", List.of(
                availabilityDay(plannedStart), availabilityDay(revisitStart))));

        var company = api();
        company.login("company@example.com", COMPANY_PASSWORD);
        var initial = owner.post("/api/service-orders", 201, firstRequest);
        assertThat(initial.path("orderType").asText()).isEqualTo("FIRST_SERVICE");
        assertThat(company.post("/api/service-orders/" + initial.path("id").asText() + "/cancel", 200, null)
                .path("currentStatus").asText()).isEqualTo("CANCELLED");
        var branchId = company.post("/api/branches", 201, Map.of("name", "Oddział " + suffix)).path("id").asText();
        var technicianEmail = "tech-" + suffix + "@example.com";
        var technicianId = company.post("/api/technicians", 201, Map.of("email", technicianEmail,
                "displayName", "Serwisant audytu", "branchId", branchId, "password", TEMPORARY_PASSWORD)).path("id").asText();
        var technician = api();
        technician.login(technicianEmail, TEMPORARY_PASSWORD);
        assertThat(technician.get("/api/users/me").path("passwordChangeRequired").asBoolean()).isTrue();
        technician.put("/api/users/me/password", 204, Map.of("currentPassword", TEMPORARY_PASSWORD,
                "newPassword", TECHNICIAN_PASSWORD));
        technician = api();
        technician.login(technicianEmail, TECHNICIAN_PASSWORD);
        assertThat(technician.get("/api/users/me").path("passwordChangeRequired").asBoolean()).isFalse();

        var order = owner.post("/api/service-orders", 201, orderRequest);
        assertThat(order.path("orderType").asText()).isEqualTo(orderType);
        var orderId = order.path("id").asText();
        var orderPath = "/api/service-orders/" + orderId;
        assertThat(order.path("currentStatus").asText()).isEqualTo("NEW");
        assertThat(company.get("/api/service-orders?status=NEW")).anySatisfy(item ->
                assertThat(item.path("id").asText()).isEqualTo(orderId));
        var assignment = company.put(orderPath + "/assignment", 200, Map.of("expectedVersion", 0,
                "branchIds", List.of(branchId), "technicianIds", List.of(), "coordinatorTechnicianId", technicianId));
        assertThat(assignment.path("status").asText()).isEqualTo("ASSIGNED");
        assertThat(technician.get(orderPath).path("coordinator").path("id").asText()).isEqualTo(technicianId);

        var expectedHistory = new ArrayList<>(List.of("NEW", "ASSIGNED"));
        var lastVisitStart = plannedStart;
        if (orderType.equals("INSPECTION")) {
            runVisit(owner, company, technician, orderPath, technicianId, plannedStart, "REVISIT_REQUIRED");
            expectedHistory.addAll(List.of("AWAITING_SCHEDULING", "VISIT_CONFIRMED", "IN_PROGRESS", "REVISIT_REQUIRED"));
            assertThat(company.get(orderPath).path("currentStatus").asText()).isEqualTo("REVISIT_REQUIRED");
            lastVisitStart = revisitStart;
        }
        var completedVisitPath = runVisit(owner, company, technician, orderPath, technicianId, lastVisitStart, "COMPLETED");
        expectedHistory.addAll(List.of("AWAITING_SCHEDULING", "VISIT_CONFIRMED", "IN_PROGRESS", "COMPLETED", "CLOSED"));
        assertThat(company.post(orderPath + "/close", 409, null).path("code").asText()).isEqualTo("REPORT_NOT_FINALIZED");

        var reportPath = orderPath + "/report";
        var draft = technician.put(reportPath, 200, Map.of("actionsDone", "Czyszczenie", "diagnosis", "Zatkany filtr",
                "resolution", "Wyczyszczono filtr"));
        owner.request("GET", reportPath, 404, null, null);
        when(visitClock.instant()).thenReturn(lastVisitStart.plusMinutes(40).toInstant());
        var report = technician.post(reportPath + "/finalize", 200, null);
        assertThat(report.path("id").asText()).isEqualTo(draft.path("id").asText());
        assertThat(technician.put(reportPath, 409, Map.of("diagnosis", "Zmieniona diagnoza"))
                .path("code").asText()).isEqualTo("REPORT_ALREADY_FINALIZED");
        when(visitClock.instant()).thenReturn(lastVisitStart.plusMinutes(45).toInstant());
        var closed = company.post(orderPath + "/close", 200, null);
        assertThat(closed.path("currentStatus").asText()).isEqualTo("CLOSED");
        assertThat(closed.path("reportFinalized").asBoolean()).isTrue();
        assertThat(OffsetDateTime.parse(closed.path("closedAt").asText()).toInstant())
                .isAfter(OffsetDateTime.parse(report.path("finalizedAt").asText()).toInstant());
        for (var reader : List.of(owner, company, technician)) {
            assertThat(reader.get(orderPath).path("currentStatus").asText()).isEqualTo("CLOSED");
            assertThat(reader.get(reportPath).path("diagnosis").asText()).isEqualTo("Zatkany filtr");
        }
        var staffing = Map.of("technicianIds", List.of(technicianId), "coordinatorTechnicianId", technicianId);
        company.post(orderPath + "/visits", 403, staffing);
        technician.post(orderPath + "/visits", 404, staffing);
        company.put(completedVisitPath + "/staffing", 409, staffing);
        company.post(completedVisitPath + "/cancel", 409, null);
        technician.post(completedVisitPath + "/start", 404, null);
        var outsider = api();
        outsider.login("owner@example.com", COMPANY_PASSWORD);
        outsider.request("GET", reportPath, 404, null, null);
        assertThat(jdbc.queryForList("select status from order_status_history where service_order_id = ? order by changed_at",
                String.class, UUID.fromString(orderId))).containsExactlyElementsOf(expectedHistory);
    }

    private static Map<String, Object> availabilityDay(OffsetDateTime start) {
        return Map.of("dayOfWeek", start.getDayOfWeek().getValue(), "intervals", List.of(Map.of("from", "08:00", "to", "16:00")));
    }

    private String runVisit(Api owner, Api company, Api technician, String orderPath, String technicianId,
                            OffsetDateTime start, String outcome) throws Exception {
        assertThat(company.get(orderPath).path("currentStatus").asText()).isIn("ASSIGNED", "REVISIT_REQUIRED");
        assertThat(technician.get(orderPath + "/visits/candidates")).anySatisfy(candidate ->
                assertThat(candidate.path("id").asText()).isEqualTo(technicianId));
        var staffing = Map.of("technicianIds", List.of(technicianId), "coordinatorTechnicianId", technicianId);
        company.post(orderPath + "/visits", 403, staffing);
        var visit = technician.post(orderPath + "/visits", 201, staffing);
        var visitPath = orderPath + "/visits/" + visit.path("id").asText();
        assertThat(visit.path("status").asText()).isEqualTo("DRAFT");
        assertThat(company.get(orderPath).path("currentStatus").asText()).isEqualTo("AWAITING_SCHEDULING");
        assertThat(company.get(orderPath + "/visits").path("visits").path(0)).isEqualTo(visit);
        var proposed = technician.post(visitPath + "/proposals", 200,
                Map.of("startsAt", start.toString(), "endsAt", start.plusHours(1).toString()));
        assertThat(company.get(orderPath + "/visits").path("visits").path(0)).isEqualTo(proposed);
        var acceptPath = visitPath + "/proposals/" + proposed.path("currentProposal").path("id").asText() + "/accept";
        technician.post(acceptPath, 403, null);
        var confirmed = owner.post(acceptPath, 200, null);
        assertThat(confirmed.path("status").asText()).isEqualTo("CONFIRMED");
        assertThat(company.get(orderPath).path("currentStatus").asText()).isEqualTo("VISIT_CONFIRMED");
        for (var reader : List.of(owner, company, technician)) {
            assertThat(reader.get(orderPath + "/visits").path("visits").path(0)).isEqualTo(confirmed);
        }
        when(visitClock.instant()).thenReturn(start.toInstant());
        assertThat(technician.post(visitPath + "/start", 200, null).path("status").asText()).isEqualTo("IN_PROGRESS");
        when(visitClock.instant()).thenReturn(start.plusMinutes(30).toInstant());
        assertThat(technician.post(visitPath + "/complete", 200, Map.of("outcome", outcome))
                .path("outcome").asText()).isEqualTo(outcome);
        return visitPath;
    }
}
