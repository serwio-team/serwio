package serwio.asset.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import serwio.asset.model.ServiceObjectQrCode;

public interface ServiceObjectQrCodeRepository extends JpaRepository<ServiceObjectQrCode, UUID> {
    Optional<ServiceObjectQrCode> findByPublicId(UUID publicId);
}
