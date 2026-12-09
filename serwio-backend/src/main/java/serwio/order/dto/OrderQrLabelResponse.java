package serwio.order.dto;

public record OrderQrLabelResponse(
        String path,
        String serviceObjectName,
        String locationName,
        String addressLine,
        String city
) {}
