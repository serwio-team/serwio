package serwio.asset.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import serwio.account.repository.UserAccountRepository;
import serwio.asset.dto.DevicePanelResponse;
import serwio.exception.ResourceNotFoundException;
import serwio.order.model.ServiceOrder;
import serwio.order.repository.ServiceOrderRepository;
import serwio.report.dto.ServiceReportResponse;
import serwio.report.repository.ServiceReportRepository;
import serwio.security.CurrentUser;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DevicePanelService {
    private final ServiceOrderRepository orders;
    private final ServiceReportRepository reports;
    private final ServiceObjectQrCodeService qrCodes;
    private final UserAccountRepository accounts;
    private final CurrentUser currentUser;

    public DevicePanelResponse get(UUID objectId) {
        var userId = currentUser.id();
        var role = accounts.findById(userId)
                .orElseThrow(() -> new AccessDeniedException("Brak konta użytkownika.")).getRole();
        var visibleOrders = switch (role) {
            case "SERVICE_COMPANY" -> orders.findForCompanyDevicePanel(objectId, userId);
            case "TECHNICIAN" -> orders.findForTechnicianDevicePanel(objectId, userId);
            default -> throw new AccessDeniedException("Konto nie ma dostępu do panelu urządzenia.");
        };
        if (visibleOrders.isEmpty()) {
            throw new ResourceNotFoundException("Nie znaleziono dostępnego urządzenia.");
        }

        var object = visibleOrders.getFirst().getServiceObject();
        var location = object.getLocation();
        var current = visibleOrders.stream().filter(order -> order.getClosedAt() == null)
                .findFirst().map(DevicePanelResponse.Order::from).orElse(null);
        var history = visibleOrders.stream().filter(order -> current == null || !current.id().equals(order.getId()))
                .map(DevicePanelResponse.Order::from).toList();
        var visibleOrderIds = visibleOrders.stream().map(ServiceOrder::getId).toList();
        var finalReports = reports.findAllByServiceOrderIdInAndFinalizedAtIsNotNullOrderByFinalizedAtDescIdAsc(
                visibleOrderIds).stream().map(ServiceReportResponse::from).toList();
        return new DevicePanelResponse(object.getId(), object.getName(), object.getType(),
                object.getManufacturer(), object.getModel(), object.getSerialNumber(),
                new DevicePanelResponse.Location(location.getId(), location.getName(), location.getAddressLine(),
                        location.getCity(), location.getPostalCode(), location.getCountry(), location.getTimezone()),
                current, qrCodes.status(object), history, finalReports);
    }
}
