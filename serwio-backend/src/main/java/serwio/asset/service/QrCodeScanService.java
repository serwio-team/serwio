package serwio.asset.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import serwio.account.repository.UserAccountRepository;
import serwio.asset.dto.QrCodeResolutionResponse;
import serwio.asset.dto.QrCodeResolutionResponse.Target;
import serwio.asset.model.ServiceObject;
import serwio.asset.model.ServiceObjectQrCode.Status;
import serwio.asset.repository.ServiceObjectQrCodeRepository;
import serwio.asset.repository.ServiceObjectRepository;
import serwio.exception.ResourceNotFoundException;
import serwio.order.repository.ServiceOrderRepository;
import serwio.security.CurrentUser;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class QrCodeScanService {
    private final ServiceObjectQrCodeRepository qrCodes;
    private final ServiceObjectRepository objects;
    private final ServiceOrderRepository orders;
    private final UserAccountRepository accounts;
    private final CurrentUser currentUser;

    public QrCodeResolutionResponse resolve(UUID publicId) {
        var userId = currentUser.id();
        var role = accounts.findById(userId)
                .orElseThrow(() -> new AccessDeniedException("Brak konta użytkownika.")).getRole();
        var history = qrCodes.findByPublicId(publicId);
        var object = history.map(code -> code.getServiceObject())
                .or(() -> objects.findByPublicIdAndActiveTrueAndQrGeneratedAtIsNotNull(publicId))
                .orElseThrow(QrCodeScanService::notFound);
        if (!Boolean.TRUE.equals(object.getActive())) {
            throw notFound();
        }

        var target = authorizedTarget(role, userId, object);
        if (!publicId.equals(object.getPublicId()) || history.filter(code -> code.getStatus() == Status.REVOKED).isPresent()) {
            return new QrCodeResolutionResponse(Status.REVOKED, null, null, null, false);
        }
        var canConfirm = "TECHNICIAN".equals(role) && history.filter(code -> code.getConfirmedAt() != null).isEmpty()
                && !orders.findOrdersForQrConfirmation(object.getId(), userId).isEmpty();
        return new QrCodeResolutionResponse(Status.ACTIVE, target, object.getId(), object.getName(), canConfirm);
    }

    private Target authorizedTarget(String role, UUID userId, ServiceObject object) {
        return switch (role) {
            case "ASSET_OWNER" -> {
                if (!object.getLocation().getAssetOwner().getUser().getId().equals(userId)) {
                    throw notFound();
                }
                yield Target.OWNER_DEVICE;
            }
            case "SERVICE_COMPANY" -> {
                if (!orders.existsByServiceObjectIdAndServiceCompanyUserId(object.getId(), userId)) {
                    throw notFound();
                }
                yield Target.DEVICE_PANEL;
            }
            case "TECHNICIAN" -> {
                if (!orders.hasTechnicianReadAccessToObject(object.getId(), userId)) {
                    throw notFound();
                }
                yield Target.DEVICE_PANEL;
            }
            default -> throw notFound();
        };
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Nie znaleziono dostępnego kodu QR.");
    }
}
