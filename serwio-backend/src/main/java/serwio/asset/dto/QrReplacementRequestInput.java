package serwio.asset.dto;

import jakarta.validation.constraints.Size;
import serwio.asset.model.QrReplacementRequest;

public record QrReplacementRequestInput(
        @Size(max = QrReplacementRequest.MAX_DESCRIPTION_LENGTH, message = "Opis jest za długi.")
        String description
) {}
