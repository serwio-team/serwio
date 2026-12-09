package serwio.asset.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import serwio.account.model.UserAccount;

@Entity
@Table(name = "qr_replacement_request", indexes = @Index(
        name = "idx_qr_replacement_request_object", columnList = "service_object_id, closed_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QrReplacementRequest {
    public static final int MAX_DESCRIPTION_LENGTH = 100_000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_object_id", nullable = false)
    private ServiceObject serviceObject;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by_user_id", nullable = false)
    private UserAccount requestedByUser;

    @Size(max = MAX_DESCRIPTION_LENGTH)
    @Column(columnDefinition = "text")
    private String description;

    @Column(nullable = false)
    private OffsetDateTime requestedAt;

    private OffsetDateTime closedAt;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "replacement_code_id")
    private ServiceObjectQrCode replacementCode;

    public QrReplacementRequest(ServiceObject serviceObject, UserAccount requestedByUser, String description,
                                OffsetDateTime requestedAt) {
        this.serviceObject = serviceObject;
        this.requestedByUser = requestedByUser;
        this.description = description;
        this.requestedAt = requestedAt;
    }

    public void close(ServiceObjectQrCode replacement, OffsetDateTime now) {
        replacementCode = replacement;
        closedAt = now;
    }
}
