package serwio.rest.asset;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import serwio.asset.model.ServiceObject;
import serwio.asset.model.ServiceObjectQrCode;
import serwio.asset.repository.QrReplacementRequestRepository;
import serwio.asset.repository.ServiceObjectQrCodeRepository;
import serwio.asset.service.ServiceObjectQrCodeService;
import serwio.restsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class QrReplacementApiTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeService qrCodes;
    @Autowired private QrReplacementRequestRepository requests;
    @Autowired private ServiceObjectQrCodeRepository codeHistory;

    @Test
    void ownerCanRequestReplacementWithOptionalDescriptionWithoutAnOrder() throws Exception {
        var object = objectWithoutOrder();
        createCode(object);
        var session = login(owner);
        request(object.getId(), session, """
                {"description":"  Nieczytelna naklejka  "}
                """).andExpect(status().isCreated())
                .andExpect(jsonPath("$.serviceObjectId").value(object.getId().toString()))
                .andExpect(jsonPath("$.requestedByUserId").value(owner.getId().toString()))
                .andExpect(jsonPath("$.description").value("Nieczytelna naklejka"))
                .andExpect(jsonPath("$.requestedAt").isString())
                .andExpect(jsonPath("$.closedAt").doesNotExist());
        assertThat(jdbc.queryForObject("select count(*) from service_order where service_object_id = ?",
                Integer.class, object.getId())).isZero();
        request(object.getId(), session, "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QR_REPLACEMENT_ALREADY_REQUESTED"));

        var another = objectWithoutOrder();
        createCode(another);
        request(another.getId(), session, "").andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").doesNotExist());
    }

    @Test
    void rejectsOtherAccountsAndDevicesWithoutAGeneratedCode() throws Exception {
        var object = objectWithoutOrder();
        var path = requestPath(object.getId());
        mvc.perform(post(path).with(csrf())).andExpect(status().isUnauthorized());
        request(object.getId(), login(companyA), "{}").andExpect(status().isForbidden());
        request(object.getId(), login(account("ASSET_OWNER", "ACTIVE")), "{}").andExpect(status().isNotFound());
        request(object.getId(), login(owner), "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QR_CODE_NOT_GENERATED"));
        assertThat(requests.findByServiceObjectIdAndClosedAtIsNull(object.getId())).isEmpty();
    }

    @Test
    void parallelRequestsLeaveOneOpenRequest() throws Exception {
        var object = objectWithoutOrder();
        createCode(object);
        var first = login(owner);
        var second = login(owner);
        assertThat(concurrently(
                () -> request(object.getId(), first, "{}").andReturn().getResponse().getStatus(),
                () -> request(object.getId(), second, "{}").andReturn().getResponse().getStatus()))
                .containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject("select count(*) from qr_replacement_request where service_object_id = ?",
                Integer.class, object.getId())).isEqualTo(1);
    }

    @Test
    void replacementRevokesTheOldCodeClosesTheRequestAndRequiresAnotherConfirmation() throws Exception {
        var oldId = createCode(serviceObject);
        var ownerSession = login(owner);
        request(serviceObject.getId(), ownerSession, "{}").andExpect(status().isCreated());
        var open = requests.findByServiceObjectIdAndClosedAtIsNull(serviceObject.getId()).orElseThrow();
        confirmVisit(login(companyA), List.of(t1.getId()), t1, nextTuesday(9));
        var performer = login(technicianLogin);
        mvc.perform(post(codePath(oldId) + "/confirm").session(performer).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.confirmed").value(true));

        var result = replace(oldId, performer).andExpect(status().isOk())
                .andExpect(jsonPath("$.qrCode.confirmed").value(false)).andReturn();
        var newId = UUID.fromString(mapper.readTree(result.getResponse().getContentAsString()).path("publicId").asText());
        assertThat(newId).isNotEqualTo(oldId);
        assertThat(objects.findById(serviceObject.getId()).orElseThrow().getPublicId()).isEqualTo(newId);
        assertThat(requests.findByServiceObjectIdAndClosedAtIsNull(serviceObject.getId())).isEmpty();
        assertThat(requests.findById(open.getId()).orElseThrow().getClosedAt()).isNotNull();
        var previous = codeHistory.findByPublicId(oldId).orElseThrow();
        var replacement = codeHistory.findByPublicId(newId).orElseThrow();
        assertThat(previous.getStatus()).isEqualTo(ServiceObjectQrCode.Status.REVOKED);
        assertThat(previous.getConfirmedAt()).isNotNull();
        assertThat(previous.getRevokedByUser().getId()).isEqualTo(technicianLogin.getId());
        assertThat(previous.getRevokedAt()).isEqualTo(replacement.getGeneratedAt());
        assertThat(replacement.getGeneratedByUser().getId()).isEqualTo(technicianLogin.getId());
        assertThat(replacement.getPreviousCode().getId()).isEqualTo(previous.getId());

        mvc.perform(get(codePath(oldId)).session(ownerSession)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"));
        replace(oldId, performer).andExpect(status().isNotFound());
        mvc.perform(post(codePath(newId) + "/confirm").session(performer).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.confirmed").value(true));
        request(serviceObject.getId(), ownerSession, "{}").andExpect(status().isCreated());
    }

    @Test
    void assignedTechniciansCanReplaceACodeWithoutAVisitOrRequest() throws Exception {
        var publicId = createCode(serviceObject);
        var company = login(companyA);
        var performer = login(technicianLogin);
        replace(publicId, performer).andExpect(status().isNotFound());
        replace(publicId, company).andExpect(status().isForbidden());
        replace(publicId, login(owner)).andExpect(status().isForbidden());

        put(company, body(0, List.of(a2.getId()), List.of(t1.getId()), t1.getId())).andExpect(status().isOk());
        mvc.perform(get(orderPath(orderId)).session(performer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReplaceQr").value(true));
        var unassignedColleague = technician(account("TECHNICIAN", "ACTIVE"), a1, "Bez przydziału", true);
        replace(publicId, login(unassignedColleague.getUser())).andExpect(status().isNotFound());
        replace(publicId, login(tb1.getUser())).andExpect(status().isNotFound());
        mvc.perform(post(codePath(publicId) + "/replace").session(performer)).andExpect(status().isForbidden());
        replace(publicId, performer).andExpect(status().isOk());
        assertThat(requests.findByServiceObjectIdAndClosedAtIsNull(serviceObject.getId())).isEmpty();
        var replacement = objects.findById(serviceObject.getId()).orElseThrow().getPublicId();
        assertThat(replacement).isNotEqualTo(publicId);
        assertThat(visits.findAllByServiceOrderIdOrderByCreatedAtDescIdAsc(orderId)).isEmpty();
        mvc.perform(post(codePath(replacement) + "/confirm").session(performer).with(csrf()))
                .andExpect(status().isNotFound());

        var visitId = postDraft(orderId, company, List.of(t1.getId()), t1.getId());
        var otherAssignee = login(t2.getUser());
        mvc.perform(get(orderPath(orderId)).session(otherAssignee)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReplaceQr").value(true));
        replace(replacement, otherAssignee).andExpect(status().isOk());
        var latestCode = objects.findById(serviceObject.getId()).orElseThrow().getPublicId();
        mvc.perform(post(orderPath(orderId) + "/visits/" + visitId + "/cancel").session(company).with(csrf()))
                .andExpect(status().isOk());
        mvc.perform(get(orderPath(orderId)).session(performer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReplaceQr").value(true));
        replace(latestCode, performer).andExpect(status().isOk());
        var currentCode = objects.findById(serviceObject.getId()).orElseThrow().getPublicId();

        put(company, body(1, List.of(a2.getId()), List.of(), t2.getId())).andExpect(status().isOk());
        mvc.perform(get(orderPath(orderId)).session(performer)).andExpect(status().isNotFound());
        replace(currentCode, performer).andExpect(status().isNotFound());
        mvc.perform(get(orderPath(orderId)).session(otherAssignee)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReplaceQr").value(true));

        orderAction(orderId, "cancel", company).andExpect(status().isOk());
        mvc.perform(get(orderPath(orderId)).session(otherAssignee)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReplaceQr").value(false));
        replace(currentCode, otherAssignee).andExpect(status().isNotFound());
        assertThat(objects.findById(serviceObject.getId()).orElseThrow().getPublicId()).isEqualTo(currentCode);
    }

    @Test
    void cannotReplaceIsConsistentForAnInactiveObjectOrMissingActiveCode() throws Exception {
        var company = login(companyA);
        var assignee = login(technicianLogin);
        put(company, body(0, List.of(a1.getId()), List.of(), t1.getId())).andExpect(status().isOk());
        mvc.perform(get(orderPath(orderId)).session(assignee)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReplaceQr").value(false));

        var code = createCode(serviceObject);
        var inactiveTechnician = login(tInactive.getUser());
        replace(code, inactiveTechnician).andExpect(status().isNotFound());
        jdbc.update("update service_object_qr_code set status = 'REVOKED' where public_id = ?", code);
        mvc.perform(get(orderPath(orderId)).session(assignee)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReplaceQr").value(false));
        replace(code, assignee).andExpect(status().isNotFound());

        var activeCode = createCode(serviceObject);
        assertThat(activeCode).isNotEqualTo(code);
        jdbc.update("update service_object set active = false where id = ?", serviceObject.getId());
        mvc.perform(get(orderPath(orderId)).session(assignee)).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReplaceQr").value(false));
        replace(activeCode, assignee).andExpect(status().isNotFound());
    }

    @Test
    void concurrentReplacementsProduceOneNewCode() throws Exception {
        var publicId = createCode(serviceObject);
        put(login(companyA), body(0, List.of(a1.getId()), List.of(), t1.getId())).andExpect(status().isOk());
        var first = login(technicianLogin);
        var second = login(technicianLogin);
        assertThat(concurrently(
                () -> replace(publicId, first).andReturn().getResponse().getStatus(),
                () -> replace(publicId, second).andReturn().getResponse().getStatus()))
                .containsExactlyInAnyOrder(200, 404);
        assertThat(jdbc.queryForObject("select count(*) from service_object_qr_code where service_object_id = ?",
                Integer.class, serviceObject.getId())).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void replacementRechecksAccessAfterConcurrentTechnicianUpdate(boolean deactivate) throws Exception {
        var publicId = createCode(serviceObject);
        request(serviceObject.getId(), login(owner), "{}").andExpect(status().isCreated());
        var company = login(companyA);
        var performer = login(technicianLogin);
        put(company, body(0, List.of(a1.getId()), List.of(), t1.getId())).andExpect(status().isOk());

        try (var executor = Executors.newSingleThreadExecutor()) {
            var replacement = new TransactionTemplate(transactionManager).execute(transaction -> {
                technicians.findForUpdateById(t1.getId()).orElseThrow();
                var pending = executor.submit(() -> replace(publicId, performer).andReturn().getResponse().getStatus());
                try {
                    // H2 pokazuje sesję oczekującą na blokadę tej transakcji.
                    var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    var waiting = false;
                    while (!pending.isDone() && System.nanoTime() < deadline) {
                        if (jdbc.queryForObject("select count(*) from information_schema.sessions where blocker_id = session_id()",
                                Integer.class) > 0) {
                            waiting = true;
                            break;
                        }
                        Thread.sleep(10);
                    }
                    assertThat(waiting).isTrue();
                    var branchId = deactivate ? a1.getId() : a2.getId();
                    mvc.perform(putRequest("/api/technicians/" + t1.getId(), Map.of("branchId", branchId,
                                    "displayName", t1.getDisplayName(), "active", !deactivate))
                            .session(company).with(csrf())).andExpect(status().isOk());
                    return pending;
                } catch (Exception exception) {
                    throw new AssertionError(exception);
                }
            });
            assertThat(replacement.get(10, TimeUnit.SECONDS)).isEqualTo(404);
        }

        assertThat(objects.findById(serviceObject.getId()).orElseThrow().getPublicId()).isEqualTo(publicId);
        assertThat(codeHistory.findByPublicId(publicId).orElseThrow().getStatus())
                .isEqualTo(ServiceObjectQrCode.Status.ACTIVE);
        assertThat(requests.findByServiceObjectIdAndClosedAtIsNull(serviceObject.getId())).isPresent();
    }

    @Test
    void rollbackKeepsTheOriginalCodeAndTheOpenRequest() throws Exception {
        var publicId = createCode(serviceObject);
        request(serviceObject.getId(), login(owner), "{}").andExpect(status().isCreated());
        put(login(companyA), body(0, List.of(), List.of(t1.getId()), t1.getId())).andExpect(status().isOk());
        var performer = login(technicianLogin);
        new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
            try {
                replace(publicId, performer).andExpect(status().isOk());
            } catch (Exception exception) {
                throw new AssertionError(exception);
            }
            codeHistory.flush();
            assertThat(requests.findByServiceObjectIdAndClosedAtIsNull(serviceObject.getId())).isEmpty();
            transaction.setRollbackOnly();
        });

        assertThat(codeHistory.findByPublicId(publicId).orElseThrow().getStatus())
                .isEqualTo(ServiceObjectQrCode.Status.ACTIVE);
        assertThat(objects.findById(serviceObject.getId()).orElseThrow().getPublicId()).isEqualTo(publicId);
        assertThat(requests.findByServiceObjectIdAndClosedAtIsNull(serviceObject.getId())).isPresent();
        assertThat(jdbc.queryForObject("select count(*) from service_object_qr_code where service_object_id = ?",
                Integer.class, serviceObject.getId())).isEqualTo(1);
    }

    @Test
    void showsTheRequestAndReplacementFlagsOnTheObjectAndVisibleOrders() throws Exception {
        var oldId = createCode(serviceObject);
        var ownerSession = login(owner);
        var company = login(companyA);
        var performer = login(technicianLogin);
        var objectPath = "/api/service-objects/" + serviceObject.getId();
        request(serviceObject.getId(), ownerSession, """
                {"description":"Kod jest starty"}
                """).andExpect(status().isCreated());

        mvc.perform(get(objectPath).session(ownerSession)).andExpect(status().isOk())
                .andExpect(jsonPath("$.qrReplacementRequested").value(true))
                .andExpect(jsonPath("$.replacementQrUnconfirmed").value(false));
        mvc.perform(get(orderPath(orderId)).session(performer)).andExpect(status().isNotFound());
        confirmVisit(company, List.of(t1.getId()), t1, nextTuesday(9));
        mvc.perform(get(orderPath(orderId)).session(performer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.qrReplacementRequested").value(true))
                .andExpect(jsonPath("$.qrReplacementRequest.description").value("Kod jest starty"))
                .andExpect(jsonPath("$.canReplaceQr").value(true));
        var item = "$[?(@.id == '%s')]".formatted(orderId);
        mvc.perform(get(ORDERS_PATH).session(company)).andExpect(status().isOk())
                .andExpect(jsonPath(item + ".qrReplacementRequested", contains(true)))
                .andExpect(jsonPath(item + ".replacementQrUnconfirmed", contains(false)));

        replace(oldId, performer).andExpect(status().isOk());
        var newId = objects.findById(serviceObject.getId()).orElseThrow().getPublicId();
        mvc.perform(get(objectPath).session(ownerSession)).andExpect(status().isOk())
                .andExpect(jsonPath("$.qrReplacementRequested").value(false))
                .andExpect(jsonPath("$.replacementQrUnconfirmed").value(true))
                .andExpect(jsonPath("$.qrReplacementRequest").doesNotExist());
        mvc.perform(get(orderPath(orderId)).session(company)).andExpect(status().isOk())
                .andExpect(jsonPath("$.replacementQrUnconfirmed").value(true));
        mvc.perform(get(ORDERS_PATH).session(company)).andExpect(status().isOk())
                .andExpect(jsonPath(item + ".qrReplacementRequested", contains(false)))
                .andExpect(jsonPath(item + ".replacementQrUnconfirmed", contains(true)));

        mvc.perform(post(codePath(newId) + "/confirm").session(performer).with(csrf())).andExpect(status().isOk());
        mvc.perform(get(ORDERS_PATH).session(company)).andExpect(status().isOk())
                .andExpect(jsonPath(item + ".replacementQrUnconfirmed", contains(false)));
    }

    @Test
    void servicingCompanyAndAssignedTechnicianReadTheSameCodeAndRequestHistory() throws Exception {
        var oldId = createCode(serviceObject);
        var ownerSession = login(owner);
        var company = login(companyA);
        var performer = login(technicianLogin);
        var path = "/api/service-objects/" + serviceObject.getId() + "/qr-history";
        request(serviceObject.getId(), ownerSession, "{}").andExpect(status().isCreated());
        mvc.perform(get(path).session(performer)).andExpect(status().isNotFound());
        mvc.perform(get(path).session(company)).andExpect(status().isOk())
                .andExpect(jsonPath("$.requests[0].requestedByUserId").value(owner.getId().toString()))
                .andExpect(jsonPath("$.requests[0].closedAt").doesNotExist());
        confirmVisit(company, List.of(t1.getId()), t1, nextTuesday(9));
        mvc.perform(post(codePath(oldId) + "/confirm").session(performer).with(csrf()))
                .andExpect(status().isOk());
        replace(oldId, performer).andExpect(status().isOk());
        var newId = objects.findById(serviceObject.getId()).orElseThrow().getPublicId();
        mvc.perform(post(codePath(newId) + "/confirm").session(performer).with(csrf()))
                .andExpect(status().isOk());

        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).session(ownerSession)).andExpect(status().isForbidden());
        mvc.perform(get(path).session(login(companyB))).andExpect(status().isNotFound());
        var companyHistory = mvc.perform(get(path).session(company)).andExpect(status().isOk())
                .andExpect(jsonPath("$.codes[*].publicId", contains(newId.toString(), oldId.toString())))
                .andExpect(jsonPath("$.codes[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.codes[0].previousPublicId").value(oldId.toString()))
                .andExpect(jsonPath("$.codes[0].generatedAt").isString())
                .andExpect(jsonPath("$.codes[0].generatedByUserId").value(technicianLogin.getId().toString()))
                .andExpect(jsonPath("$.codes[0].confirmedAt").isString())
                .andExpect(jsonPath("$.codes[0].confirmedByUserId").value(technicianLogin.getId().toString()))
                .andExpect(jsonPath("$.codes[1].status").value("REVOKED"))
                .andExpect(jsonPath("$.codes[1].generatedAt").isString())
                .andExpect(jsonPath("$.codes[1].generatedByUserId").value(owner.getId().toString()))
                .andExpect(jsonPath("$.codes[1].confirmedAt").isString())
                .andExpect(jsonPath("$.codes[1].confirmedByUserId").value(technicianLogin.getId().toString()))
                .andExpect(jsonPath("$.codes[1].revokedAt").isString())
                .andExpect(jsonPath("$.codes[1].revokedByUserId").value(technicianLogin.getId().toString()))
                .andExpect(jsonPath("$.requests[0].requestedAt").isString())
                .andExpect(jsonPath("$.requests[0].requestedByUserId").value(owner.getId().toString()))
                .andExpect(jsonPath("$.requests[0].closedAt").isString())
                .andExpect(jsonPath("$.requests[0].replacementPublicId").value(newId.toString()))
                .andReturn().getResponse().getContentAsString();
        var technicianHistory = mvc.perform(get(path).session(performer)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(mapper.readTree(technicianHistory)).isEqualTo(mapper.readTree(companyHistory));
    }

    @Test
    void historyUsesPersonalBranchAndHistoricalOrderAccess() throws Exception {
        var company = login(companyA);
        var assigned = login(technicianLogin);
        var colleague = technician(account("TECHNICIAN", "ACTIVE"), a1, "Inny serwisant oddziału", true);
        var colleagueSession = login(colleague.getUser());
        var path = "/api/service-objects/" + serviceObject.getId() + "/qr-history";
        var unknown = "/api/service-objects/" + UUID.randomUUID() + "/qr-history";

        mvc.perform(get(unknown).session(company)).andExpect(status().isNotFound());
        mvc.perform(get(unknown).session(assigned)).andExpect(status().isNotFound());
        mvc.perform(get(path).session(assigned)).andExpect(status().isNotFound());
        mvc.perform(get(path).session(company)).andExpect(status().isOk())
                .andExpect(jsonPath("$.codes").isEmpty()).andExpect(jsonPath("$.requests").isEmpty());

        put(company, body(0, List.of(), List.of(t1.getId()), t1.getId())).andExpect(status().isOk());
        mvc.perform(get(path).session(assigned)).andExpect(status().isOk());
        mvc.perform(get(path).session(colleagueSession)).andExpect(status().isNotFound());

        put(company, body(1, List.of(a1.getId()), List.of(), t1.getId())).andExpect(status().isOk());
        mvc.perform(get(path).session(colleagueSession)).andExpect(status().isOk());
        mvc.perform(get(path).session(login(tInactive.getUser()))).andExpect(status().isNotFound());
        mvc.perform(get(path).session(login(t2.getUser()))).andExpect(status().isNotFound());
        mvc.perform(get(path).session(login(tb1.getUser()))).andExpect(status().isNotFound());

        orderAction(orderId, "cancel", company).andExpect(status().isOk());
        moveTechnician(company, colleague, a2);
        mvc.perform(get(path).session(colleagueSession)).andExpect(status().isOk());
        mvc.perform(get(path).session(assigned)).andExpect(status().isOk());
        var newMember = technician(account("TECHNICIAN", "ACTIVE"), a1, "Nowy serwisant oddziału", true);
        mvc.perform(get(path).session(login(newMember.getUser()))).andExpect(status().isNotFound());
        jdbc.update("update service_object set active = false where id = ?", serviceObject.getId());
        mvc.perform(get(path).session(company)).andExpect(status().isOk());
        mvc.perform(get(path).session(assigned)).andExpect(status().isOk());
    }

    @Test
    void showsTheLegacyCodeWithoutInventingAnAuthorOrWritingHistory() throws Exception {
        var publicId = UUID.randomUUID();
        jdbc.update("update service_object set public_id = ?, qr_generated_at = ? where id = ?",
                publicId, now().minusDays(1), serviceObject.getId());
        var company = login(companyA);
        put(company, body(0, List.of(), List.of(t1.getId()), t1.getId())).andExpect(status().isOk());
        var path = "/api/service-objects/" + serviceObject.getId() + "/qr-history";
        for (var reader : List.of(company, login(technicianLogin))) {
            mvc.perform(get(path).session(reader)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.codes.length()").value(1))
                    .andExpect(jsonPath("$.codes[0].publicId").value(publicId.toString()))
                    .andExpect(jsonPath("$.codes[0].status").value("ACTIVE"))
                    .andExpect(jsonPath("$.codes[0].generatedAt").isString())
                    .andExpect(jsonPath("$.codes[0].generatedByUserId").doesNotExist());
        }
        assertThat(codeHistory.findByPublicId(publicId)).isEmpty();
        var unrelated = objectWithoutOrder();
        createCode(unrelated);
        mvc.perform(get("/api/service-objects/" + unrelated.getId() + "/qr-history").session(company))
                .andExpect(status().isNotFound());
    }

    private ServiceObject objectWithoutOrder() {
        return objectAtNewLocation(owners.findByUserId(owner.getId()).orElseThrow(), "Lokalizacja wymiany QR");
    }

    private UUID createCode(ServiceObject object) {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            var locked = objects.findForUpdateByIdAndActiveTrueAndLocationAssetOwnerUserId(object.getId(), owner.getId())
                    .orElseThrow();
            qrCodes.ensureActiveCode(locked, owner, now());
            return locked.getPublicId();
        });
    }

    private ResultActions request(UUID objectId, MockHttpSession session, String body) throws Exception {
        return mvc.perform(post(requestPath(objectId)).session(session).with(csrf())
                .contentType("application/json").content(body));
    }

    private static String requestPath(UUID objectId) {
        return "/api/service-objects/" + objectId + "/qr-replacement-requests";
    }

    private ResultActions replace(UUID publicId, MockHttpSession session) throws Exception {
        return mvc.perform(post(codePath(publicId) + "/replace").session(session).with(csrf()));
    }

    private static String codePath(UUID publicId) {
        return "/api/qr-codes/" + publicId;
    }
}
