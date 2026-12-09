package serwio.asset.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import serwio.account.model.UserAccount;

@Entity
@Table(name = "service_object_qr_code", indexes = @Index(
        name = "idx_service_object_qr_code_history", columnList = "service_object_id, generated_at"))
@Getter
@Setter
@NoArgsConstructor
public class ServiceObjectQrCode {
    public enum Status { ACTIVE, REVOKED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_object_id", nullable = false)
    @NotNull
    private ServiceObject serviceObject;

    @Column(name = "public_id", nullable = false, unique = true)
    @NotNull
    private UUID publicId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @NotNull
    private Status status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "generated_by_user_id")
    private UserAccount generatedByUser;

    @Column(name = "generated_at", nullable = false)
    @NotNull
    private OffsetDateTime generatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "confirmed_by_user_id")
    private UserAccount confirmedByUser;

    @Column(name = "confirmed_at")
    private OffsetDateTime confirmedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "revoked_by_user_id")
    private UserAccount revokedByUser;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "previous_code_id")
    private ServiceObjectQrCode previousCode;
}
