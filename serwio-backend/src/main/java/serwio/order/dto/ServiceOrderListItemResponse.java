package serwio.order.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.UUID;

public record ServiceOrderListItemResponse(
        UUID id, UUID serviceObjectId, String serviceObjectName, UUID locationId,
        String locationName, String orderType, String currentStatus, OffsetDateTime createdAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean qrUnconfirmed,
        boolean qrReplacementRequested, boolean replacementQrUnconfirmed) {}
