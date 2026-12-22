package serwio.order.dto;

import java.time.OffsetDateTime;
import java.util.UUID;
import serwio.asset.dto.QrCodeStatusResponse;
import serwio.asset.dto.QrReplacementRequestResponse;

public record TechnicianServiceOrderResponse(
        UUID id, UUID serviceObjectId, String serviceObjectName,
        UUID locationId, String locationName, String addressLine, String city, String timezone,
        String orderType, String description, String currentStatus, OffsetDateTime createdAt,
        Coordinator coordinator, boolean firstOrder, QrCodeStatusResponse qrCode,
        OrderQrLabelResponse qrLabel, boolean qrReplacementRequested, boolean replacementQrUnconfirmed,
        QrReplacementRequestResponse qrReplacementRequest, QrReplacementRequestResponse latestQrReplacementRequest,
        boolean canReplaceQr) implements ServiceOrderDetailsResponse {

    public record Coordinator(UUID id, String displayName) {}
}
