package serwio.asset.dto;

import java.util.UUID;
import serwio.asset.model.ServiceObjectQrCode;

public record QrCodeResolutionResponse(
        ServiceObjectQrCode.Status status,
        Target target,
        UUID serviceObjectId
) {
    public enum Target { OWNER_DEVICE, DEVICE_PANEL }
}
