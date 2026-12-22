package serwio.visit.service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import serwio.exception.FieldValidationException;
import serwio.exception.ResourceNotFoundException;
import serwio.order.model.OrderStatus;
import serwio.order.model.OrderStatusHistory;
import serwio.order.model.ServiceOrder;
import serwio.order.repository.OrderStatusHistoryRepository;
import serwio.order.repository.ServiceOrderRepository;
import serwio.security.CurrentUser;
import serwio.technician.model.Technician;
import serwio.technician.repository.TechnicianRepository;
import serwio.visit.dto.ServiceVisitResponse;
import serwio.visit.dto.VisitStaffingRequest;
import serwio.visit.model.ServiceVisit;
import serwio.visit.model.VisitOutcome;
import serwio.visit.model.VisitProposalStatus;
import serwio.visit.model.VisitStatus;
import serwio.visit.model.VisitTechnician;
import serwio.visit.model.VisitTechnicianId;
import serwio.visit.repository.ServiceVisitRepository;
import serwio.visit.repository.VisitProposalRepository;
import serwio.visit.repository.VisitTechnicianRepository;

@Service
@RequiredArgsConstructor
public class VisitStaffingService {
    private final ServiceOrderRepository orders;
    private final ServiceVisitRepository visits;
    private final VisitTechnicianRepository technicians;
    private final TechnicianRepository technicianProfiles;
    private final VisitProposalRepository proposals;
    private final OrderStatusHistoryRepository history;
    private final CurrentUser currentUser;
    private final ServiceVisitService readService;
    private final VisitReservationLocks reservationLocks;
    private final Clock clock;

    @Transactional
    public ServiceVisitResponse create(UUID orderId, VisitStaffingRequest request) {
        var userId = currentUser.id();
        var order = orders.findForUpdateByIdForTechnician(orderId, userId)
                .orElseThrow(() -> orderNotFound(orderId));
        var actorId = technicianProfiles.findIdByUserId(userId)
                .orElseThrow(() -> orderNotFound(orderId));
        var eligibleIds = orders.findEligibleTechnicianIds(orderId);
        if (!eligibleIds.contains(actorId)) {
            throw orderNotFound(orderId);
        }
        var status = order.getCurrentStatus();
        if (order.getClosedAt() != null
                || (!OrderStatus.ASSIGNED.name().equals(status) && !OrderStatus.REVISIT_REQUIRED.name().equals(status))
                || visits.existsByServiceOrderIdAndStatusNotIn(orderId, List.of(
                        VisitStatus.CANCELLED.name(), VisitStatus.COMPLETED.name()))) {
            throw new VisitConflictException("INVALID_VISIT_STATE", "Nie można utworzyć wizyty dla tego zlecenia.");
        }
        var ids = validateStaffIds(request);
        lockStaff(eligibleIds, ids);
        if (!orders.hasCurrentTechnicianAccess(orderId, userId)) {
            throw orderNotFound(orderId);
        }
        var staff = validateStaff(orderId, ids);
        var coordinator = coordinator(staff, request.coordinatorTechnicianId());
        if (!actorId.equals(coordinator.getId())) {
            throw new FieldValidationException(Map.of("coordinatorTechnicianId",
                    List.of("Serwisant tworzący wizytę musi być jej koordynatorem.")));
        }
        var now = OffsetDateTime.now(clock);
        var visit = new ServiceVisit();
        visit.setServiceOrder(order);
        visit.setCoordinatorTechnician(coordinator);
        visit.setStatus(VisitStatus.DRAFT.name());
        visit.setCreatedAt(now);
        visits.save(visit);
        technicians.saveAll(staff.stream().map(technician -> membership(visit, technician)).toList());

        order.setCurrentStatus(OrderStatus.AWAITING_SCHEDULING.name());
        history.save(OrderStatusHistory.forChange(order, coordinator.getUser(), now));
        return readService.response(visit, ZoneId.of(order.getServiceObject().getLocation().getTimezone()));
    }

    @Transactional
    public ServiceVisitResponse replace(UUID orderId, UUID visitId, VisitStaffingRequest request) {
        var order = lockCompanyOrder(orderId);
        var visit = findVisit(orderId, visitId);
        if (order.getClosedAt() != null || !VisitStatus.DRAFT.name().equals(visit.getStatus())) {
            throw new VisitConflictException("INVALID_VISIT_STATE", "Obsadę można zmienić podczas uzgadniania terminu.");
        }
        var after = validateStaffIds(request);
        lockStaff(orders.findEligibleTechnicianIds(orderId), after);
        var staff = validateStaff(orderId, after);
        var previous = technicians.findAllByVisitIdOrderByTechnicianDisplayNameAscTechnicianIdAsc(visitId);
        var before = previous.stream().map(member -> member.getId().getTechnicianId()).collect(Collectors.toSet());
        if (!before.equals(after) || !visit.getCoordinatorTechnician().getId().equals(request.coordinatorTechnicianId())) {
            technicians.deleteAll(previous.stream().filter(member -> !after.contains(member.getId().getTechnicianId())).toList());
            technicians.saveAll(staff.stream().filter(member -> !before.contains(member.getId()))
                    .map(member -> membership(visit, member)).toList());
            visit.setCoordinatorTechnician(coordinator(staff, request.coordinatorTechnicianId()));
            expirePendingProposal(order, visitId, OffsetDateTime.now(clock));
        }
        return readService.response(visit, ZoneId.of(order.getServiceObject().getLocation().getTimezone()));
    }

    @Transactional
    public ServiceVisitResponse cancel(UUID orderId, UUID visitId) {
        var order = lockCompanyOrder(orderId);
        var visit = findVisit(orderId, visitId);
        var draft = VisitStatus.DRAFT.name().equals(visit.getStatus())
                && OrderStatus.AWAITING_SCHEDULING.name().equals(order.getCurrentStatus());
        var confirmed = VisitStatus.CONFIRMED.name().equals(visit.getStatus())
                && OrderStatus.VISIT_CONFIRMED.name().equals(order.getCurrentStatus());
        if (order.getClosedAt() != null || (!draft && !confirmed)) {
            throw new VisitConflictException("INVALID_VISIT_STATE", "Tej wizyty nie można anulować.");
        }
        var location = confirmed ? reservationLocks.lock(visit).location() : order.getServiceObject().getLocation();
        var now = OffsetDateTime.now(clock);
        if (confirmed && (visit.getStartsAt() == null || !visit.getStartsAt().isAfter(now))) {
            throw new VisitConflictException("INVALID_VISIT_STATE", "Potwierdzoną wizytę można anulować przed jej rozpoczęciem.");
        }

        markCancelled(visit, now);
        var revisit = visits.existsByServiceOrderIdAndStatusAndOutcome(orderId, VisitStatus.COMPLETED.name(),
                VisitOutcome.REVISIT_REQUIRED);
        order.setCurrentStatus((revisit ? OrderStatus.REVISIT_REQUIRED : OrderStatus.ASSIGNED).name());
        history.save(OrderStatusHistory.forChange(order, order.getServiceCompany().getUser(), now));
        return readService.response(visit, ZoneId.of(location.getTimezone()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelForOrder(ServiceOrder order, OffsetDateTime now) {
        visits.findByServiceOrderIdAndStatusIn(order.getId(), List.of(VisitStatus.DRAFT.name(), VisitStatus.CONFIRMED.name()))
                .ifPresent(visit -> {
                    if (VisitStatus.CONFIRMED.name().equals(visit.getStatus())) reservationLocks.lock(visit);
                    markCancelled(visit, now);
                });
    }

    private void markCancelled(ServiceVisit visit, OffsetDateTime now) {
        expirePendingProposal(visit.getServiceOrder(), visit.getId(), now);
        visit.setStatus(VisitStatus.CANCELLED.name());
    }

    private void expirePendingProposal(ServiceOrder order, UUID visitId, OffsetDateTime now) {
        proposals.findFirstByVisitIdAndStatusOrderByCreatedAtDescIdAsc(visitId, VisitProposalStatus.PENDING.name())
                .ifPresent(proposal -> {
                    proposal.setStatus(VisitProposalStatus.EXPIRED.name());
                    proposal.setRespondedByUser(order.getServiceCompany().getUser());
                    proposal.setRespondedAt(now);
                });
    }

    private ServiceVisit findVisit(UUID orderId, UUID visitId) {
        return visits.findByIdAndServiceOrderId(visitId, orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Nie znaleziono wizyty: " + visitId));
    }

    private ServiceOrder lockCompanyOrder(UUID orderId) {
        return orders.findForUpdateByIdAndServiceCompanyUserId(orderId, currentUser.id())
                .orElseThrow(() -> orderNotFound(orderId));
    }

    private static ResourceNotFoundException orderNotFound(UUID orderId) {
        return new ResourceNotFoundException("Nie znaleziono zlecenia: " + orderId);
    }

    private static Set<UUID> validateStaffIds(VisitStaffingRequest request) {
        var ids = new HashSet<>(request.technicianIds());
        if (ids.size() != request.technicianIds().size()) {
            throw new FieldValidationException(Map.of("technicianIds", List.of("Wykonawcy nie mogą się powtarzać.")));
        }
        if (!ids.contains(request.coordinatorTechnicianId())) {
            throw new FieldValidationException(Map.of("coordinatorTechnicianId", List.of("Wybierz koordynatora z obsady.")));
        }
        return ids;
    }

    private void lockStaff(List<UUID> eligibleIds, Set<UUID> requestedIds) {
        var selectedIds = eligibleIds.stream().filter(requestedIds::contains).toList();
        if (selectedIds.size() != requestedIds.size()) {
            throw invalidStaff();
        }
        // Kolejność identyfikatorów z bazy jest taka sama jak podczas rezerwacji terminu.
        for (var id : selectedIds) {
            technicianProfiles.findForUpdateById(id).orElseThrow(VisitStaffingService::invalidStaff);
        }
    }

    private List<Technician> validateStaff(UUID orderId, Set<UUID> ids) {
        var staff = orders.findEligibleTechnicians(orderId).stream().filter(t -> ids.contains(t.getId())).toList();
        if (staff.size() != ids.size()) {
            throw invalidStaff();
        }
        return staff;
    }

    private static FieldValidationException invalidStaff() {
        return new FieldValidationException(Map.of("technicianIds", List.of("Wykonawca nie ma dostępu do zlecenia.")));
    }

    private static Technician coordinator(List<Technician> staff, UUID id) {
        return staff.stream().filter(technician -> technician.getId().equals(id)).findFirst().orElseThrow();
    }

    private static VisitTechnician membership(ServiceVisit visit, Technician technician) {
        var membership = new VisitTechnician();
        membership.setId(new VisitTechnicianId(visit.getId(), technician.getId()));
        membership.setVisit(visit);
        membership.setTechnician(technician);
        return membership;
    }
}
