package serwio.asset.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import serwio.account.model.UserAccount;
import serwio.asset.dto.QrCodeStatusResponse;
import serwio.asset.dto.QrReplacementRequestResponse;
import serwio.asset.dto.QrReplacementResponse;
import serwio.asset.model.ServiceObject;
import serwio.asset.model.ServiceObjectQrCode;
import serwio.asset.repository.QrReplacementRequestRepository;
import serwio.asset.repository.ServiceObjectQrCodeRepository;
import serwio.asset.repository.ServiceObjectRepository;
import serwio.exception.ConflictException;
import serwio.exception.ResourceNotFoundException;
import serwio.order.repository.ServiceOrderRepository;
import serwio.security.CurrentUser;
import serwio.technician.model.Technician;
import serwio.technician.repository.TechnicianRepository;

@Service
@RequiredArgsConstructor
public class ServiceObjectQrCodeService {
    private final ServiceObjectQrCodeRepository qrCodes;
    private final QrReplacementRequestRepository replacementRequests;
    private final ServiceObjectRepository objects;
    private final ServiceOrderRepository orders;
    private final TechnicianRepository technicians;
    private final CurrentUser currentUser;

    @Transactional(readOnly = true)
    public QrCodeStatusResponse status(ServiceObject object) {
        var generatedAt = object.getQrGeneratedAt();
        if (generatedAt == null || object.getPublicId() == null) {
            return new QrCodeStatusResponse(false, null, false, null, null, null);
        }
        var code = qrCodes.findByPublicId(object.getPublicId()).orElse(null);
        if (code != null) {
            var inactiveCode = code.getStatus() != ServiceObjectQrCode.Status.ACTIVE;
            var differentObject = !object.getId().equals(code.getServiceObject().getId());

            if (inactiveCode || differentObject) {
                return new QrCodeStatusResponse(false, null, false, null, null, null);
            }
        }
        return status(generatedAt, code);
    }

    private QrCodeStatusResponse status(OffsetDateTime generatedAt, ServiceObjectQrCode code) {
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

    @Transactional(readOnly = true)
    public Set<UUID> unconfirmedPublicIds(Collection<ServiceObject> serviceObjects) {
        var unconfirmed = serviceObjects.stream()
                .filter(object -> object.getPublicId() != null && object.getQrGeneratedAt() != null)
                .map(ServiceObject::getPublicId)
                .collect(Collectors.toCollection(HashSet::new));
        if (!unconfirmed.isEmpty()) {
            unconfirmed.removeAll(qrCodes.findPublicIdsNotRequiringConfirmation(
                    unconfirmed, ServiceObjectQrCode.Status.REVOKED));
        }
        return unconfirmed;
    }

    @Transactional
    public QrCodeStatusResponse confirmApplication(UUID publicId) {
        var userId = currentUser.id();
        var object = objects.findForUpdateByPublicIdAndActiveTrueAndQrGeneratedAtIsNotNull(publicId)
                .orElseThrow(ServiceObjectQrCodeService::unavailableForConfirmation);
        var technician = lockEligibleTechnician(orders.findOrdersForQrConfirmation(object.getId(), userId), userId,
                orderId -> orders.canConfirmQrForOrder(orderId, userId))
                .orElseThrow(ServiceObjectQrCodeService::unavailableForConfirmation);

        var code = activeCode(object);
        if (code.getConfirmedAt() == null) {
            code.setConfirmedByUser(technician.getUser());
            code.setConfirmedAt(OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS));
        }
        return status(object.getQrGeneratedAt(), code);
    }

    @Transactional
    public QrReplacementResponse replace(UUID publicId) {
        var userId = currentUser.id();
        var object = objects.findForUpdateByPublicIdAndActiveTrueAndQrGeneratedAtIsNotNull(publicId)
                .orElseThrow(ServiceObjectQrCodeService::unavailableForReplacement);
        var actor = lockEligibleTechnician(orders.findOrdersForQrReplacement(object.getId(), userId), userId,
                orderId -> orders.canReplaceQrForOrder(orderId, userId))
                .orElseThrow(ServiceObjectQrCodeService::unavailableForReplacement).getUser();

        var previous = activeCode(object);
        var now = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        previous.setStatus(ServiceObjectQrCode.Status.REVOKED);
        previous.setRevokedAt(now);
        previous.setRevokedByUser(actor);

        var newPublicId = UUID.randomUUID();
        var replacement = saveActiveCode(object, newPublicId, now, actor);
        replacement.setPreviousCode(previous);
        object.setPublicId(newPublicId);
        object.setQrGeneratedAt(now);
        var closedRequest = replacementRequests.findByServiceObjectIdAndClosedAtIsNull(object.getId())
                .map(request -> {
                    request.close(replacement, now);
                    return QrReplacementRequestResponse.from(request);
                }).orElse(null);
        return new QrReplacementResponse(newPublicId, status(now, replacement), closedRequest);
    }

    private ServiceObjectQrCode activeCode(ServiceObject object) {
        var publicId = object.getPublicId();
        var code = qrCodes.findByPublicId(publicId)
                .orElseGet(() -> saveActiveCode(object, publicId, object.getQrGeneratedAt(), null));
        if (code.getStatus() != ServiceObjectQrCode.Status.ACTIVE || !object.getId().equals(code.getServiceObject().getId())) {
            throw new ResourceNotFoundException("Nie znaleziono aktywnego kodu QR.");
        }
        return code;
    }

    private Optional<Technician> lockEligibleTechnician(Collection<UUID> candidates, UUID userId,
                                                      Predicate<UUID> stillEligible) {
        // Zachowaj kolejność blokad: zlecenia przed serwisantem, tak jak przy zmianach wizyt i raportów.
        var lockedOrders = candidates.stream()
                .filter(orderId -> orders.findForUpdateByIdForTechnician(orderId, userId).isPresent())
                .toList();
        if (lockedOrders.isEmpty()) {
            return Optional.empty();
        }
        return technicians.findForUpdateByUserId(userId)
                .filter(technician -> lockedOrders.stream().anyMatch(stillEligible));
    }

    private static ResourceNotFoundException unavailableForConfirmation() {
        return new ResourceNotFoundException("Nie znaleziono kodu QR dostępnego do potwierdzenia.");
    }

    private static ResourceNotFoundException unavailableForReplacement() {
        return new ResourceNotFoundException("Nie znaleziono kodu QR dostępnego do wymiany.");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void ensureActiveCode(ServiceObject object, UserAccount generatedBy, OffsetDateTime now) {
        var publicId = object.getPublicId();
        var generatedAt = object.getQrGeneratedAt();
        var referencedCode = publicId == null ? null : qrCodes.findByPublicId(publicId).orElse(null);
        if (referencedCode != null && !object.getId().equals(referencedCode.getServiceObject().getId())) {
            throw new ConflictException("Kod QR jest przypisany do innego obiektu serwisowego.");
        }

        var activeCodes = qrCodes.findAllByServiceObjectIdAndStatus(object.getId(), ServiceObjectQrCode.Status.ACTIVE);
        if (activeCodes.size() > 1) {
            throw new ConflictException("Obiekt serwisowy ma więcej niż jeden aktywny kod QR.");
        }
        if (!activeCodes.isEmpty()) {
            var active = activeCodes.getFirst();
            object.setPublicId(active.getPublicId());
            object.setQrGeneratedAt(active.getGeneratedAt());
            return;
        }

        if (referencedCode == null && publicId != null && generatedAt != null) {
            // Starszy zapis może zawierać kod bez wpisu historii i informacji o autorze.
            saveActiveCode(object, publicId, generatedAt, null);
            return;
        }
        if (publicId == null || referencedCode != null) {
            publicId = UUID.randomUUID();
        }
        saveActiveCode(object, publicId, now, generatedBy);
        object.setPublicId(publicId);
        object.setQrGeneratedAt(now);
    }

    private ServiceObjectQrCode saveActiveCode(ServiceObject object, UUID publicId, OffsetDateTime generatedAt,
                                               UserAccount generatedBy) {
        var code = new ServiceObjectQrCode();
        code.setServiceObject(object);
        code.setPublicId(publicId);
        code.setStatus(ServiceObjectQrCode.Status.ACTIVE);
        code.setGeneratedAt(generatedAt);
        code.setGeneratedByUser(generatedBy);
        return qrCodes.save(code);
    }
}
