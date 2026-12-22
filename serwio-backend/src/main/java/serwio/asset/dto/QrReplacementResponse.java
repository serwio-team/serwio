package serwio.asset.dto;

import java.util.UUID;

public record QrReplacementResponse(UUID publicId, QrCodeStatusResponse qrCode,
                                    QrReplacementRequestResponse closedRequest) {}
