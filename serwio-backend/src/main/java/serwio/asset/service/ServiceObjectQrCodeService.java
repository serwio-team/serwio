package serwio.asset.service;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import serwio.account.model.UserAccount;
import serwio.asset.dto.QrCodeStatusResponse;
import serwio.asset.model.ServiceObject;
import serwio.asset.model.ServiceObjectQrCode;
import serwio.asset.repository.ServiceObjectQrCodeRepository;
import serwio.technician.model.Technician;
import serwio.technician.repository.TechnicianRepository;

@Service
@RequiredArgsConstructor
public class ServiceObjectQrCodeService {
    private final ServiceObjectQrCodeRepository qrCodes;
    private final TechnicianRepository technicians;

    @Transactional(readOnly = true)
    public QrCodeStatusResponse status(ServiceObject object) {
        var generatedAt = object.getQrGeneratedAt();
        if (generatedAt == null || object.getPublicId() == null) {
            return new QrCodeStatusResponse(false, null, false, null, null, null);
        }
        var code = qrCodes.findByPublicId(object.getPublicId()).orElse(null);
        if (code == null || code.getConfirmedAt() == null) {
            return new QrCodeStatusResponse(true, generatedAt, false, null, null, null);
        }
        var confirmedBy = code.getConfirmedByUser();
        var confirmedById = confirmedBy == null ? null : confirmedBy.getId();
        var confirmedByName = confirmedById == null ? null : technicians.findByUserId(confirmedById)
                .map(Technician::getDisplayName)
                .orElse(null);
        return new QrCodeStatusResponse(true, generatedAt, true, code.getConfirmedAt(), confirmedById, confirmedByName);
    }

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
