package serwio.asset.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import serwio.asset.dto.QrReplacementRequestResponse;
import serwio.asset.model.QrReplacementRequest;
import serwio.asset.repository.QrReplacementRequestRepository;
import serwio.asset.repository.ServiceObjectRepository;
import serwio.exception.ConflictException;
import serwio.exception.ResourceNotFoundException;
import serwio.security.CurrentUser;

@Service
@RequiredArgsConstructor
public class QrReplacementRequestService {
    private final ServiceObjectRepository objects;
    private final QrReplacementRequestRepository requests;
    private final CurrentUser currentUser;

    @Transactional
    public QrReplacementRequestResponse request(UUID objectId, String description) {
        var object = objects.findForUpdateByIdAndActiveTrueAndLocationAssetOwnerUserId(objectId, currentUser.id())
                .orElseThrow(() -> new ResourceNotFoundException("Nie znaleziono aktywnego obiektu serwisowego: " + objectId));
        if (object.getPublicId() == null || object.getQrGeneratedAt() == null) {
            throw new ConflictException("QR_CODE_NOT_GENERATED", "Obiekt serwisowy nie ma kodu QR do wymiany.");
        }
        if (requests.findByServiceObjectIdAndClosedAtIsNull(objectId).isPresent()) {
            throw new ConflictException("QR_REPLACEMENT_ALREADY_REQUESTED", "Ten obiekt ma już otwartą prośbę o wymianę kodu QR.");
        }

        var owner = object.getLocation().getAssetOwner().getUser();
        var text = description == null || description.isBlank() ? null : description.strip();
        var request = new QrReplacementRequest(object, owner, text, OffsetDateTime.now(ZoneOffset.UTC));
        return QrReplacementRequestResponse.from(requests.save(request));
    }
}
