package serwio.order.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import serwio.account.repository.UserAccountRepository;
import serwio.asset.repository.ServiceObjectRepository;
import serwio.asset.service.QrReplacementReadService;
import serwio.asset.service.ServiceObjectQrCodeService;
import serwio.company.repository.ServiceCompanyRepository;
import serwio.exception.ConflictException;
import serwio.exception.ResourceNotFoundException;
import serwio.location.repository.LocationAvailabilityRepository;
import serwio.location.repository.LocationRepository;
import serwio.order.dto.*;
import serwio.order.model.*;
import serwio.order.repository.OrderStatusHistoryRepository;
import serwio.order.repository.ServiceOrderRepository;
import serwio.report.repository.ServiceReportRepository;
import serwio.security.CurrentUser;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ServiceOrderService {
    private final ServiceOrderRepository orders;
    private final OrderStatusHistoryRepository history;
    private final ServiceObjectRepository objects;
    private final ServiceObjectQrCodeService qrCodes;
    private final QrReplacementReadService qrReplacements;
    private final ServiceCompanyRepository companies;
    private final LocationRepository locations;
    private final LocationAvailabilityRepository availability;
    private final ServiceReportRepository reports;
    private final UserAccountRepository accounts;
    private final CurrentUser currentUser;

    @Transactional
    public ServiceOrderResponse create(ServiceOrderRequest request) {
        var userId = currentUser.id();
        var account = accounts.findById(userId).orElseThrow(() -> new AccessDeniedException("Brak konta użytkownika."));
        if (!"ASSET_OWNER".equals(account.getRole())) throw new AccessDeniedException("Zlecenie może utworzyć tylko właściciel obiektu.");
        var object = objects.findForUpdateByIdAndActiveTrueAndLocationAssetOwnerUserId(request.serviceObjectId(), userId)
                .orElseThrow(() -> new ResourceNotFoundException("Nie znaleziono aktywnego obiektu serwisowego: " + request.serviceObjectId()));
        var availableCompanies = companies.findAll(PageRequest.of(0, 2)).getContent();
        if (availableCompanies.size() != 1) {
            org.slf4j.LoggerFactory.getLogger(ServiceOrderService.class).error("Tworzenie zlecenia wymaga dokładnie jednej firmy serwisowej.");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Firma serwisowa nie jest poprawnie skonfigurowana.");
        }
        var locationId = object.getLocation().getId();
        // Serialize the check with changes to this location's availability.
        locations.findForUpdateById(locationId)
                .orElseThrow(() -> new ResourceNotFoundException("Nie znaleziono lokalizacji: " + locationId));
        if (!availability.existsByLocationId(locationId)) {
            throw new ConflictException("LOCATION_AVAILABILITY_REQUIRED",
                    "Ustaw godziny dostępności tej lokalizacji, aby utworzyć zlecenie.");
        }
        var firstOrder = !orders.existsByServiceObjectId(object.getId());
        if (firstOrder && request.orderType() != OrderType.FIRST_SERVICE) {
            throw new ConflictException("ORDER_TYPE_NOT_AVAILABLE", "Wybierz typ pierwszego zlecenia serwisowego.");
        }
        if (!firstOrder && request.orderType() == OrderType.FIRST_SERVICE) {
            throw new ConflictException("ORDER_TYPE_NOT_AVAILABLE", "Urządzenie ma już pierwsze zlecenie. Wybierz naprawę lub przegląd.");
        }
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        qrCodes.ensureActiveCode(object, account, now);
        var order = new ServiceOrder();
        order.setServiceObject(object);
        order.setServiceCompany(availableCompanies.getFirst());
        order.setCreatedByUser(account);
        order.setOrderType(request.orderType().name());
        order.setDescription(request.description().strip());
        order.setCurrentStatus(OrderStatus.NEW.name());
        order.setCreatedAt(now);
        orders.save(order);
        var entry = new OrderStatusHistory();
        entry.setServiceOrder(order);
        entry.setStatus(OrderStatus.NEW.name());
        entry.setChangedByUser(account);
        entry.setChangedAt(now);
        history.save(entry);
        return response(order);
    }

    public List<ServiceOrderListItemResponse> list(OrderStatus status, int page, int size) {
        var userId = currentUser.id();
        var role = role(userId);
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
        var filter = status == null ? null : status.name();
        var result = switch (role) {
            case "ASSET_OWNER" -> orders.findForOwner(userId, filter, pageable);
            case "SERVICE_COMPANY" -> orders.findForCompany(userId, filter, pageable);
            case "TECHNICIAN" -> orders.findForTechnician(userId, filter, pageable);
            default -> throw new AccessDeniedException("Brak dostępu do zleceń.");
        };
        var companyList = "SERVICE_COMPANY".equals(role);
        var technicianList = "TECHNICIAN".equals(role);
        var listedObjects = result.getContent().stream()
                .filter(order -> !technicianList || order.getClosedAt() == null)
                .map(ServiceOrder::getServiceObject).toList();
        var unconfirmed = companyList ? qrCodes.unconfirmedPublicIds(listedObjects) : Set.<UUID>of();
        var replacements = qrReplacements.states(listedObjects);
        return result.getContent().stream().map(order -> {
            var object = order.getServiceObject();
            var replacement = technicianList && order.getClosedAt() != null
                    ? QrReplacementReadService.State.NONE : replacements.get(object.getId());
            return new ServiceOrderListItemResponse(order.getId(), object.getId(), object.getName(),
                    object.getLocation().getId(), object.getLocation().getName(),
                    order.getOrderType(), order.getCurrentStatus(), order.getCreatedAt(),
                    companyList ? unconfirmed.contains(object.getPublicId()) : null,
                    replacement.requested(), replacement.replacementUnconfirmed());
        }).toList();
    }

    public ServiceOrderDetailsResponse get(UUID id) {
        var userId = currentUser.id();
        Optional<ServiceOrderDetailsResponse> result = switch (role(userId)) {
            case "ASSET_OWNER" -> orders.findByIdAndServiceObjectLocationAssetOwnerUserId(id, userId).map(this::response);
            case "SERVICE_COMPANY" -> orders.findByIdAndServiceCompanyUserId(id, userId).map(order -> response(order, true));
            case "TECHNICIAN" -> orders.findByIdForTechnician(id, userId).map(order -> technicianResponse(order, userId));
            default -> throw new AccessDeniedException("Brak dostępu do zleceń.");
        };
        return result.orElseThrow(() -> new ResourceNotFoundException("Nie znaleziono zlecenia: " + id));
    }

    private String role(UUID userId) {
        return accounts.findById(userId).orElseThrow(() -> new AccessDeniedException("Brak konta użytkownika.")).getRole();
    }

    ServiceOrderResponse response(ServiceOrder order) {
        return response(order, false);
    }

    private ServiceOrderResponse response(ServiceOrder order, boolean includeQrLabel) {
        var object = order.getServiceObject();
        var location = object.getLocation();
        var owner = location.getAssetOwner();
        var qrCode = qrCodes.status(object);
        var replacement = qrReplacements.state(object);
        return new ServiceOrderResponse(order.getId(), object.getId(), object.getName(),
                location.getId(), location.getName(), location.getAddressLine(), location.getCity(), location.getTimezone(),
                owner.getId(), owner.getName(), order.getServiceCompany().getId(), order.getOrderType(),
                order.getDescription(), order.getCurrentStatus(), order.getCreatedByUser().getId(), order.getCreatedAt(),
                order.getClosedAt(), reports.existsByServiceOrderIdAndFinalizedAtIsNotNull(order.getId()),
                isFirstOrder(order), qrCode, includeQrLabel && qrCode.generated() ? label(order) : null,
                replacement.requested(), replacement.replacementUnconfirmed(), replacement.openRequest());
    }

    private TechnicianServiceOrderResponse technicianResponse(ServiceOrder order, UUID userId) {
        var object = order.getServiceObject();
        var location = object.getLocation();
        var technician = order.getCoordinatorTechnician();
        var coordinator = technician == null ? null
                : new TechnicianServiceOrderResponse.Coordinator(technician.getId(), technician.getDisplayName());
        var qrCode = qrCodes.status(object);
        var openOrder = order.getClosedAt() == null;
        var qrLabel = openOrder && qrCode.generated() ? label(order) : null;
        var replacement = openOrder ? qrReplacements.state(object) : QrReplacementReadService.State.NONE;
        var canReplace = qrLabel != null && orders.canReplaceQrForOrder(order.getId(), userId);
        return new TechnicianServiceOrderResponse(order.getId(), object.getId(), object.getName(), location.getId(),
                location.getName(), location.getAddressLine(), location.getCity(), location.getTimezone(),
                order.getOrderType(), order.getDescription(), order.getCurrentStatus(), order.getCreatedAt(), coordinator,
                isFirstOrder(order), qrCode, qrLabel, replacement.requested(), replacement.replacementUnconfirmed(),
                replacement.openRequest(), openOrder ? qrReplacements.latestRequest(object.getId(), replacement) : null,
                canReplace);
    }

    private OrderQrLabelResponse label(ServiceOrder order) {
        var object = order.getServiceObject();
        var location = object.getLocation();
        return new OrderQrLabelResponse("/o/" + object.getPublicId(), object.getName(), location.getName(),
                location.getAddressLine(), location.getCity());
    }

    private boolean isFirstOrder(ServiceOrder order) {
        return orders.findFirstByServiceObjectIdOrderByCreatedAtAscIdAsc(order.getServiceObject().getId())
                .filter(first -> first.getId().equals(order.getId()))
                .isPresent();
    }
}
