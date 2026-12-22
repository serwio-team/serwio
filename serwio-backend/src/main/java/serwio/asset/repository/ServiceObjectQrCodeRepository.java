package serwio.asset.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import serwio.asset.model.ServiceObjectQrCode;

public interface ServiceObjectQrCodeRepository extends JpaRepository<ServiceObjectQrCode, UUID> {
    Optional<ServiceObjectQrCode> findByPublicId(UUID publicId);
    List<ServiceObjectQrCode> findAllByServiceObjectIdOrderByGeneratedAtDescIdAsc(UUID serviceObjectId);
    List<ServiceObjectQrCode> findAllByServiceObjectIdAndStatus(UUID serviceObjectId, ServiceObjectQrCode.Status status);

    @Query("""
            select code.publicId from ServiceObjectQrCode code
            where code.publicId in :publicIds and code.status = :active
                and code.confirmedAt is null and code.previousCode is not null
            """)
    Set<UUID> findUnconfirmedReplacementPublicIds(Collection<UUID> publicIds, ServiceObjectQrCode.Status active);

    @Query("""
            select code.publicId from ServiceObjectQrCode code
            where code.publicId in :publicIds and (code.confirmedAt is not null or code.status = :revoked)
            """)
    Set<UUID> findPublicIdsNotRequiringConfirmation(Collection<UUID> publicIds, ServiceObjectQrCode.Status revoked);
}
