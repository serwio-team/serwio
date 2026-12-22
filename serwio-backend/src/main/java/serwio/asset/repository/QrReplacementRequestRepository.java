package serwio.asset.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import serwio.asset.model.QrReplacementRequest;

public interface QrReplacementRequestRepository extends JpaRepository<QrReplacementRequest, UUID> {
    Optional<QrReplacementRequest> findByServiceObjectIdAndClosedAtIsNull(UUID serviceObjectId);
    Optional<QrReplacementRequest> findFirstByServiceObjectIdAndClosedAtIsNotNullOrderByRequestedAtDescIdAsc(
            UUID serviceObjectId);
    List<QrReplacementRequest> findAllByServiceObjectIdInAndClosedAtIsNull(Collection<UUID> serviceObjectIds);
    List<QrReplacementRequest> findAllByServiceObjectIdOrderByRequestedAtDescIdAsc(UUID serviceObjectId);
}
