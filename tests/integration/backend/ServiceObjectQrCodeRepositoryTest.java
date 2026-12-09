package serwio.integration.persistence;

import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import serwio.asset.model.ServiceObjectQrCode;
import serwio.asset.repository.ServiceObjectQrCodeRepository;
import serwio.restsupport.OrderApiFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceObjectQrCodeRepositoryTest extends OrderApiFixture {
    @Autowired private ServiceObjectQrCodeRepository qrCodes;

    @Test
    void storesTheActiveCodeAndKeepsTheRevokedCodeWithItsAudit() {
        var revoked = code(UUID.randomUUID());
        revoked.setStatus(ServiceObjectQrCode.Status.REVOKED);
        revoked.setConfirmedAt(revoked.getGeneratedAt().plusDays(1));
        revoked.setConfirmedByUser(technicianLogin);
        revoked.setRevokedAt(revoked.getGeneratedAt().plusDays(2));
        revoked.setRevokedByUser(technicianLogin);
        qrCodes.saveAndFlush(revoked);
        var active = qrCodes.saveAndFlush(code(UUID.randomUUID()));

        assertThat(qrCodes.findByPublicId(active.getPublicId()).orElseThrow().getStatus())
                .isEqualTo(ServiceObjectQrCode.Status.ACTIVE);
        var history = qrCodes.findByPublicId(revoked.getPublicId()).orElseThrow();
        assertThat(history.getServiceObject().getId()).isEqualTo(serviceObject.getId());
        assertThat(history.getStatus()).isEqualTo(ServiceObjectQrCode.Status.REVOKED);
        assertThat(history.getGeneratedByUser().getId()).isEqualTo(owner.getId());
        assertThat(history.getGeneratedAt()).isEqualTo(revoked.getGeneratedAt());
        assertThat(history.getConfirmedByUser().getId()).isEqualTo(technicianLogin.getId());
        assertThat(history.getConfirmedAt()).isEqualTo(revoked.getConfirmedAt());
        assertThat(history.getRevokedByUser().getId()).isEqualTo(technicianLogin.getId());
        assertThat(history.getRevokedAt()).isEqualTo(revoked.getRevokedAt());
    }

    @Test
    void reservesThePublicIdentifierEvenAfterRevocation() {
        var publicId = UUID.randomUUID();
        var revoked = code(publicId);
        revoked.setStatus(ServiceObjectQrCode.Status.REVOKED);
        revoked.setRevokedAt(now());
        revoked.setRevokedByUser(technicianLogin);
        qrCodes.saveAndFlush(revoked);

        assertThatThrownBy(() -> qrCodes.saveAndFlush(code(publicId)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private ServiceObjectQrCode code(UUID publicId) {
        var code = new ServiceObjectQrCode();
        code.setServiceObject(serviceObject);
        code.setPublicId(publicId);
        code.setStatus(ServiceObjectQrCode.Status.ACTIVE);
        code.setGeneratedByUser(owner);
        code.setGeneratedAt(now().truncatedTo(ChronoUnit.SECONDS));
        return code;
    }
}
