package serwio.asset;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import serwio.asset.model.ServiceObject;
import serwio.asset.repository.QrReplacementRequestRepository;
import serwio.asset.service.ServiceObjectQrCodeService;
import serwio.testsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class QrReplacementApiTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeService qrCodes;
    @Autowired private QrReplacementRequestRepository requests;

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
}
