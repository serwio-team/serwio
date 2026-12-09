package serwio.rest.order;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import serwio.asset.service.ServiceObjectQrCodeService;
import serwio.restsupport.OrderApiFixture;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ServiceOrderQrLabelTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeService qrCodes;

    @Test
    void showsThePrintLabelOnlyToTheCompanyAndCurrentlyAssignedTechnicians() throws Exception {
        var publicPath = createQrPath();
        var company = login(companyA);
        var technician = login(technicianLogin);

        mvc.perform(get(orderPath(orderId)).session(company))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrLabel.path").value(publicPath))
                .andExpect(jsonPath("$.qrLabel.serviceObjectName").value("Klimatyzator"))
                .andExpect(jsonPath("$.qrLabel.locationName").value("Lokalizacja"))
                .andExpect(jsonPath("$.qrLabel.addressLine").value("Testowa 1"))
                .andExpect(jsonPath("$.qrLabel.city").value("Warszawa"));
        mvc.perform(get(orderPath(orderId)).session(login(companyB))).andExpect(status().isNotFound());
        mvc.perform(get(orderPath(orderId)).session(login(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrCode.generated").value(true))
                .andExpect(jsonPath("$.qrLabel").doesNotExist());
        mvc.perform(get(orderPath(orderId)).session(technician)).andExpect(status().isNotFound());

        put(company, body(0, List.of(), List.of(t1.getId()), t1.getId())).andExpect(status().isOk());
        mvc.perform(get(orderPath(orderId)).session(technician))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstOrder").value(true))
                .andExpect(jsonPath("$.qrLabel.path").value(publicPath));

        jdbc.update("update service_order set current_status = 'CANCELLED', closed_at = ? where id = ?",
                now().plusSeconds(1), orderId);
        mvc.perform(get(orderPath(orderId)).session(technician))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrCode.generated").value(true))
                .andExpect(jsonPath("$.qrLabel").doesNotExist());
    }

    @Test
    void returnsTheLabelForAnAssignedBranchWhenTheObjectHasACode() throws Exception {
        var company = login(companyA);
        var technician = login(technicianLogin);
        put(company, body(0, List.of(a1.getId()), List.of(), t1.getId())).andExpect(status().isOk());
        mvc.perform(get(orderPath(orderId)).session(company))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrLabel").doesNotExist());
        mvc.perform(get(orderPath(orderId)).session(technician))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrLabel").doesNotExist());

        var publicPath = createQrPath();
        mvc.perform(get(orderPath(orderId)).session(technician))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qrLabel.path").value(publicPath));
        mvc.perform(get(orderPath(orderId)).session(login(t2.getUser()))).andExpect(status().isNotFound());
    }

    private String createQrPath() {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            var object = objects.findForUpdateByIdAndActiveTrueAndLocationAssetOwnerUserId(serviceObject.getId(),
                    owner.getId()).orElseThrow();
            qrCodes.ensureActiveCode(object, owner, now());
            return "/o/" + object.getPublicId();
        });
    }
}
