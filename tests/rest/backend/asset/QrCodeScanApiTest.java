package serwio.rest.asset;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import serwio.account.model.UserAccount;
import serwio.asset.service.ServiceObjectQrCodeService;
import serwio.restsupport.OrderApiFixture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class QrCodeScanApiTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeService qrCodes;

    @Test
    void showsTheRoleSpecificTargetOnlyToUsersWithObjectAccess() throws Exception {
        var publicId = createCode();
        scan(owner, publicId).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.target").value("OWNER_DEVICE"))
                .andExpect(jsonPath("$.serviceObjectId").value(serviceObject.getId().toString()));
        scan(companyA, publicId).andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("DEVICE_PANEL"))
                .andExpect(jsonPath("$.serviceObjectId").value(serviceObject.getId().toString()));
        assertUnavailable(companyB, publicId);
        assertUnavailable(account("ASSET_OWNER", "ACTIVE"), publicId);
        assertUnavailable(technicianLogin, publicId);

        put(login(companyA), body(0, List.of(a1.getId()), List.of(), t1.getId())).andExpect(status().isOk());
        scan(technicianLogin, publicId).andExpect(status().isOk())
                .andExpect(jsonPath("$.target").value("DEVICE_PANEL"))
                .andExpect(jsonPath("$.serviceObjectId").value(serviceObject.getId().toString()));
        assertUnavailable(t2.getUser(), publicId);
    }

    @Test
    void distinguishesRevokedCodesForAuthorizedUsersAndHidesUnknownOrForeignCodes() throws Exception {
        var publicId = createCode();
        jdbc.update("update service_object_qr_code set status = 'REVOKED' where public_id = ?", publicId);
        scan(owner, publicId).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REVOKED"))
                .andExpect(jsonPath("$.target").doesNotExist())
                .andExpect(jsonPath("$.serviceObjectId").doesNotExist());
        assertUnavailable(companyB, publicId);
        assertUnavailable(owner, UUID.randomUUID());
    }

    @Test
    void recognizesAnExistingIdentifierWithoutAHistoryRecord() throws Exception {
        var publicId = UUID.randomUUID();
        jdbc.update("update service_object set public_id = ?, qr_generated_at = ? where id = ?",
                publicId, now(), serviceObject.getId());
        scan(owner, publicId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        jdbc.update("update service_object set active = false where id = ?", serviceObject.getId());
        assertUnavailable(owner, publicId);
    }

    @Test
    void requiresAnAuthenticatedAccountWithOneOfTheApplicationRoles() throws Exception {
        var path = "/api/qr-codes/" + createCode();
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).session(login(account("OTHER", "ACTIVE")))).andExpect(status().isForbidden());
    }

    private UUID createCode() {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            var object = objects.findForUpdateByIdAndActiveTrueAndLocationAssetOwnerUserId(serviceObject.getId(),
                    owner.getId()).orElseThrow();
            qrCodes.ensureActiveCode(object, owner, now());
            return object.getPublicId();
        });
    }

    private void assertUnavailable(UserAccount account, UUID publicId) throws Exception {
        scan(account, publicId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Nie znaleziono dostępnego kodu QR."))
                .andExpect(jsonPath("$.serviceObjectId").doesNotExist());
    }

    private ResultActions scan(UserAccount account, UUID publicId) throws Exception {
        return mvc.perform(get("/api/qr-codes/" + publicId).session(login(account)));
    }
}
