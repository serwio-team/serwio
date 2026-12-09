package serwio.asset.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record QrCodeStatusResponse(
        boolean generated,
        OffsetDateTime generatedAt,
        boolean confirmed,
        OffsetDateTime confirmedAt,
        UUID confirmedByUserId,
        String confirmedByName
) {}
