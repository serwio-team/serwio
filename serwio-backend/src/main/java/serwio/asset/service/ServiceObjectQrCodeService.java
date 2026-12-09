package serwio.asset.service;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import serwio.account.model.UserAccount;
import serwio.asset.model.ServiceObject;
import serwio.asset.model.ServiceObjectQrCode;
import serwio.asset.repository.ServiceObjectQrCodeRepository;

@Service
@RequiredArgsConstructor
public class ServiceObjectQrCodeService {
    private final ServiceObjectQrCodeRepository qrCodes;

    @Transactional(propagation = Propagation.MANDATORY)
    public void ensureActiveCode(ServiceObject object, UserAccount generatedBy, OffsetDateTime now) {
        var publicId = object.getPublicId();
        var generatedAt = object.getQrGeneratedAt();
        if (publicId != null && generatedAt != null) {
            // Starszy zapis może zawierać kod bez wpisu historii i informacji o autorze.
            if (qrCodes.findByPublicId(publicId).isEmpty()) {
                saveActiveCode(object, publicId, generatedAt, null);
            }
            return;
        }

        if (publicId == null) {
            publicId = UUID.randomUUID();
        }
        saveActiveCode(object, publicId, now, generatedBy);
        object.setPublicId(publicId);
        object.setQrGeneratedAt(now);
    }

    private void saveActiveCode(ServiceObject object, UUID publicId, OffsetDateTime generatedAt, UserAccount generatedBy) {
        var code = new ServiceObjectQrCode();
        code.setServiceObject(object);
        code.setPublicId(publicId);
        code.setStatus(ServiceObjectQrCode.Status.ACTIVE);
        code.setGeneratedAt(generatedAt);
        code.setGeneratedByUser(generatedBy);
        qrCodes.save(code);
    }
}
