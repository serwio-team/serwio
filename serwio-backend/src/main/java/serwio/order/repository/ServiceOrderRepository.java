package serwio.order.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import serwio.order.model.ServiceOrder;
import serwio.technician.model.Technician;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface ServiceOrderRepository extends JpaRepository<ServiceOrder, UUID> {
    String ELIGIBLE_TECHNICIAN = """
            o.closedAt is null and t.user.status = 'ACTIVE'
            and t.active = true and t.branch.active = true
            and t.branch.serviceCompany = o.serviceCompany
            and (
                exists (select 1 from OrderTechnicianAssignment a
                    where a.serviceOrder = o and a.technician = t and a.unassignedAt is null)
                or exists (select 1 from OrderBranchAssignment a
                    where a.serviceOrder = o and a.branch = t.branch and a.unassignedAt is null)
            )
            """;
    String TECHNICIAN_ACCESS = "exists (select 1 from Technician t where t.user.id = :userId and "
            + ELIGIBLE_TECHNICIAN + ")";
    String TECHNICIAN_READ_ACCESS = "(" + TECHNICIAN_ACCESS + " or " + """
            (o.closedAt is not null and o.currentStatus in ('CLOSED', 'CANCELLED') and exists (
                select 1 from Technician t where t.user.id = :userId and t.user.status = 'ACTIVE'
                    and t.active = true and t.branch.serviceCompany = o.serviceCompany
                    and (
                        exists (select 1 from OrderTechnicianAssignment a
                            where a.serviceOrder = o and a.technician = t and a.assignedAt < o.closedAt
                                and (a.unassignedAt is null or a.unassignedAt >= o.closedAt))
                        or exists (select 1 from OrderBranchAssignment a, TechnicianBranchHistory membership
                            where a.serviceOrder = o and membership.technician = t and membership.branch = a.branch
                                and a.assignedAt < o.closedAt and (a.unassignedAt is null or a.unassignedAt >= o.closedAt)
                                and membership.validFrom < o.closedAt
                                and (membership.validTo is null or membership.validTo >= o.closedAt))
                    )
            )))
            """;
    String QR_CONFIRMATION_ACCESS = TECHNICIAN_ACCESS + " and " + """
            exists (select 1 from VisitTechnician visitMember
                where visitMember.visit.serviceOrder = o and visitMember.technician.user.id = :userId
                    and (
                        (o.currentStatus = 'VISIT_CONFIRMED' and visitMember.visit.status = 'CONFIRMED')
                        or (o.currentStatus = 'IN_PROGRESS' and visitMember.visit.status = 'IN_PROGRESS')
                    ))
            """;
    String QR_REPLACEMENT_ACCESS = TECHNICIAN_ACCESS + " and " + """
            exists (select 1 from VisitTechnician visitMember
                where visitMember.visit.serviceOrder = o and visitMember.technician.user.id = :userId
                    and visitMember.visit.status in ('DRAFT', 'CONFIRMED', 'IN_PROGRESS'))
            """;

    @Query("select t from Technician t, ServiceOrder o where o.id = :orderId and "
            + ELIGIBLE_TECHNICIAN + " order by t.displayName, t.id")
    List<Technician> findEligibleTechnicians(UUID orderId);

    @EntityGraph(attributePaths = {"serviceObject.location"})
    @Query("select o from ServiceOrder o where o.serviceObject.location.assetOwner.user.id = :userId and (:status is null or o.currentStatus = :status)")
    Page<ServiceOrder> findForOwner(UUID userId, String status, Pageable pageable);

    @EntityGraph(attributePaths = {"serviceObject.location"})
    @Query("select o from ServiceOrder o where o.serviceCompany.user.id = :userId and (:status is null or o.currentStatus = :status)")
    Page<ServiceOrder> findForCompany(UUID userId, String status, Pageable pageable);

    @EntityGraph(attributePaths = {"serviceObject.location"})
    @Query("select o from ServiceOrder o where (:status is null or o.currentStatus = :status) and "
            + TECHNICIAN_READ_ACCESS)
    Page<ServiceOrder> findForTechnician(UUID userId, String status, Pageable pageable);

    Optional<ServiceOrder> findFirstByServiceObjectIdOrderByCreatedAtAscIdAsc(UUID serviceObjectId);
    boolean existsByServiceObjectId(UUID serviceObjectId);
    boolean existsByServiceObjectIdAndServiceCompanyUserId(UUID serviceObjectId, UUID userId);

    @Query("select count(o) > 0 from ServiceOrder o where o.serviceObject.id = :objectId and " + TECHNICIAN_READ_ACCESS)
    boolean hasTechnicianReadAccessToObject(UUID objectId, UUID userId);

    @Query("select o.id from ServiceOrder o where o.serviceObject.id = :objectId and "
            + QR_CONFIRMATION_ACCESS + " order by o.id")
    List<UUID> findOrdersForQrConfirmation(UUID objectId, UUID userId);

    @Query("select count(o) > 0 from ServiceOrder o where o.id = :orderId and " + QR_CONFIRMATION_ACCESS)
    boolean canConfirmQrForOrder(UUID orderId, UUID userId);

    @Query("select o.id from ServiceOrder o where o.serviceObject.id = :objectId and "
            + QR_REPLACEMENT_ACCESS + " order by o.id")
    List<UUID> findOrdersForQrReplacement(UUID objectId, UUID userId);

    @Query("select count(o) > 0 from ServiceOrder o where o.id = :orderId and " + QR_REPLACEMENT_ACCESS)
    boolean canReplaceQrForOrder(UUID orderId, UUID userId);

    Optional<ServiceOrder> findByIdAndServiceObjectLocationAssetOwnerUserId(UUID id, UUID userId);
    Optional<ServiceOrder> findByIdAndServiceCompanyUserId(UUID id, UUID userId);

    @EntityGraph(attributePaths = {"serviceObject.location", "coordinatorTechnician"})
    @Query("select o from ServiceOrder o where o.id = :id and " + TECHNICIAN_READ_ACCESS)
    Optional<ServiceOrder> findByIdForTechnician(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ServiceOrder> findForUpdateByIdAndServiceCompanyUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from ServiceOrder o where o.id = :id and " + TECHNICIAN_ACCESS)
    Optional<ServiceOrder> findForUpdateByIdForTechnician(UUID id, UUID userId);

    @Query("select count(o) > 0 from ServiceOrder o where o.id = :id and " + TECHNICIAN_ACCESS)
    boolean hasCurrentTechnicianAccess(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select o from ServiceOrder o where o.id = :id and exists (
                select 1 from ServiceObject obj where obj = o.serviceObject and obj.location.assetOwner.user.id = :userId)
            """)
    Optional<ServiceOrder> findForUpdateByIdForOwner(UUID id, UUID userId);

    @EntityGraph(attributePaths = "serviceObject.location")
    @Query("""
            select o from ServiceOrder o
            where o.serviceObject.id = :objectId and o.serviceObject.active = true
                and o.serviceCompany.user.id = :userId
            order by o.createdAt desc, o.id
            """)
    List<ServiceOrder> findForCompanyDevicePanel(UUID objectId, UUID userId);

    @EntityGraph(attributePaths = "serviceObject.location")
    @Query("select o from ServiceOrder o where o.serviceObject.id = :objectId and o.serviceObject.active = true and "
            + TECHNICIAN_READ_ACCESS + " order by o.createdAt desc, o.id")
    List<ServiceOrder> findForTechnicianDevicePanel(UUID objectId, UUID userId);
}
