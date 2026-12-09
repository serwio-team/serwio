package serwio.asset.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import serwio.order.model.ServiceOrder;
import serwio.report.dto.ServiceReportResponse;

public record DevicePanelResponse(
        UUID id,
        String name,
        String type,
        String manufacturer,
        String model,
        String serialNumber,
        Location location,
        Order currentOrder,
        QrCodeStatusResponse qrCode,
        List<Order> orderHistory,
        List<ServiceReportResponse> finalReports
) {
    public record Location(UUID id, String name, String addressLine, String city,
                           String postalCode, String country, String timezone) {}

    public record Order(UUID id, String orderType, String currentStatus, OffsetDateTime createdAt, OffsetDateTime closedAt) {
        public static Order from(ServiceOrder order) {
            return new Order(order.getId(), order.getOrderType(), order.getCurrentStatus(),
                    order.getCreatedAt(), order.getClosedAt());
        }
    }
}
