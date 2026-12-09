package serwio.asset.dto;

import java.time.OffsetDateTime;
import java.util.UUID;
import serwio.asset.model.QrReplacementRequest;

public record QrReplacementRequestResponse(
        UUID id,
        UUID serviceObjectId,
        UUID requestedByUserId,
        String description,
        OffsetDateTime requestedAt,
        OffsetDateTime closedAt
) {
    public static QrReplacementRequestResponse from(QrReplacementRequest request) {
        return new QrReplacementRequestResponse(request.getId(), request.getServiceObject().getId(),
                request.getRequestedByUser().getId(), request.getDescription(), request.getRequestedAt(),
                request.getClosedAt());
    }
}
