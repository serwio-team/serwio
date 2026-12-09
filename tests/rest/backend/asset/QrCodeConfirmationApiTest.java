package serwio.rest.asset;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import serwio.asset.repository.ServiceObjectQrCodeRepository;
import serwio.asset.service.ServiceObjectQrCodeService;
import serwio.restsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class QrCodeConfirmationApiTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeService qrCodes;
    @Autowired private ServiceObjectQrCodeRepository history;

    @Test
    void anyVisitPerformerCanConfirmAndRetriesKeepTheFirstConfirmation() throws Exception {
        var publicId = createCode();
        confirmVisit(login(companyA), List.of(t1.getId(), t2.getId()), t1, nextTuesday(9));
        var performer = login(t2.getUser());
        mvc.perform(get("/api/qr-codes/" + publicId).session(performer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceObjectName").value(serviceObject.getName()))
                .andExpect(jsonPath("$.canConfirmApplication").value(true));

        var firstResponse = confirm(publicId, performer).andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed").value(true))
                .andExpect(jsonPath("$.confirmedByUserId").value(t2.getUser().getId().toString()))
                .andExpect(jsonPath("$.confirmedByName").value(t2.getDisplayName()))
                .andReturn().getResponse().getContentAsString();
        var retry = confirm(publicId, login(technicianLogin)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(mapper.readTree(retry)).isEqualTo(mapper.readTree(firstResponse));
        var stored = history.findByPublicId(publicId).orElseThrow();
        assertThat(stored.getConfirmedByUser().getId()).isEqualTo(t2.getUser().getId());
        assertThat(stored.getConfirmedAt()).isNotNull();
        mvc.perform(get("/api/qr-codes/" + publicId).session(performer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canConfirmApplication").value(false));
        mvc.perform(get(orderPath(orderId)).session(login(companyA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrCode.confirmed").value(true));
    }

    @Test
    void confirmsInProgressButRejectsFinishedVisitsAndRevokedCodes() throws Exception {
        var publicId = createCode();
        var company = login(companyA);
        var coordinator = login(technicianLogin);
        var planned = nextTuesday(9);
        var visitId = confirmVisit(company, List.of(t1.getId()), t1, planned);
        var visitPath = orderPath(orderId) + "/visits/" + visitId;
        when(visitClock.instant()).thenReturn(planned.toInstant());
        mvc.perform(post(visitPath + "/start").session(coordinator).with(csrf())).andExpect(status().isOk());

        jdbc.update("update service_object_qr_code set status = 'REVOKED' where public_id = ?", publicId);
        confirm(publicId, coordinator).andExpect(status().isNotFound());
        jdbc.update("update service_object_qr_code set status = 'ACTIVE' where public_id = ?", publicId);
        confirm(publicId, coordinator).andExpect(status().isOk());

        when(visitClock.instant()).thenReturn(planned.plusMinutes(25).toInstant());
        visitWrite(post(visitPath + "/complete"), coordinator, Map.of("outcome", "COMPLETED"))
                .andExpect(status().isOk());
        confirm(publicId, coordinator).andExpect(status().isNotFound());
    }

    @Test
    void rejectsWrongRolesOrPerformersAndRequiresCsrf() throws Exception {
        var publicId = createCode();
        var coordinator = login(technicianLogin);
        var company = login(companyA);
        put(company, body(0, List.of(a1.getId(), a2.getId()), List.of(), t1.getId()))
                .andExpect(status().isOk());
        var visitId = postDraft(orderId, company, List.of(t1.getId()), t1.getId());

        confirm(publicId, coordinator).andExpect(status().isNotFound());
        confirmDraft(visitId, t1, nextTuesday(9));
        mvc.perform(post(confirmPath(publicId)).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post(confirmPath(publicId)).session(coordinator)).andExpect(status().isForbidden());
        confirm(publicId, login(owner)).andExpect(status().isForbidden());
        confirm(publicId, company).andExpect(status().isForbidden());
        confirm(publicId, login(t2.getUser())).andExpect(status().isNotFound());
        confirm(UUID.randomUUID(), coordinator).andExpect(status().isNotFound());
        assertThat(history.findByPublicId(publicId).orElseThrow().getConfirmedAt()).isNull();
        mvc.perform(get("/api/qr-codes/" + publicId).session(login(t2.getUser())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canConfirmApplication").value(false));
    }

    @Test
    void simultaneousConfirmationsReturnOneStoredAuthorAndTime() throws Exception {
        var publicId = createCode();
        confirmVisit(login(companyA), List.of(t1.getId(), t2.getId()), t1, nextTuesday(9));
        var first = login(technicianLogin);
        var second = login(t2.getUser());
        var responses = concurrently(
                () -> confirm(publicId, first).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                () -> confirm(publicId, second).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(mapper.readTree(responses.getFirst())).isEqualTo(mapper.readTree(responses.getLast()));
    }

    @Test
    void showsTheCompanyFlagOnlyForAnActiveUnconfirmedCode() throws Exception {
        var company = login(companyA);
        var technician = login(technicianLogin);
        var ownerProfile = owners.findByUserId(owner.getId()).orElseThrow();
        var objectWithoutCode = objectAtNewLocation(ownerProfile, "Lokalizacja bez kodu");
        var orderWithoutCode = newOrder(firmA, "NEW", objectWithoutCode);
        var publicId = createCode();
        confirmVisit(company, List.of(t1.getId()), t1, nextTuesday(9));
        var flag = "$[?(@.id == '%s')].qrUnconfirmed";

        mvc.perform(get(ORDERS_PATH).session(company))
                .andExpect(status().isOk())
                .andExpect(jsonPath(flag.formatted(orderId), contains(true)))
                .andExpect(jsonPath(flag.formatted(orderWithoutCode.getId()), contains(false)));
        mvc.perform(get(ORDERS_PATH).session(login(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(flag.formatted(orderId)).isEmpty());
        mvc.perform(get(ORDERS_PATH).session(technician))
                .andExpect(status().isOk())
                .andExpect(jsonPath(flag.formatted(orderId)).isEmpty());

        confirm(publicId, technician).andExpect(status().isOk());
        mvc.perform(get(ORDERS_PATH).session(company))
                .andExpect(status().isOk())
                .andExpect(jsonPath(flag.formatted(orderId), contains(false)));
    }

    @Test
    void completingTheVisitDoesNotRequireQrConfirmation() throws Exception {
        createCode();
        var company = login(companyA);
        var technician = login(technicianLogin);
        var planned = nextTuesday(9);
        var visitId = confirmVisit(company, List.of(t1.getId()), t1, planned);
        var visitPath = orderPath(orderId) + "/visits/" + visitId;
        when(visitClock.instant()).thenReturn(planned.toInstant());
        mvc.perform(post(visitPath + "/start").session(technician).with(csrf())).andExpect(status().isOk());
        when(visitClock.instant()).thenReturn(planned.plusMinutes(25).toInstant());

        visitWrite(post(visitPath + "/complete"), technician, Map.of("outcome", "COMPLETED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(get(ORDERS_PATH).session(company))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '%s')].qrUnconfirmed".formatted(orderId), contains(true)));
    }

    private UUID createCode() {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            var object = objects.findForUpdateByIdAndActiveTrueAndLocationAssetOwnerUserId(serviceObject.getId(),
                    owner.getId()).orElseThrow();
            qrCodes.ensureActiveCode(object, owner, now());
            return object.getPublicId();
        });
    }

    private ResultActions confirm(UUID publicId, MockHttpSession session) throws Exception {
        return mvc.perform(post(confirmPath(publicId)).session(session).with(csrf()));
    }

    private static String confirmPath(UUID publicId) {
        return "/api/qr-codes/" + publicId + "/confirm";
    }
}
