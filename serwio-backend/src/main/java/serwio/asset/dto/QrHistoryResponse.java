package serwio.asset.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import serwio.account.model.UserAccount;
import serwio.asset.model.ServiceObjectQrCode;

public record QrHistoryResponse(List<Code> codes, List<QrReplacementRequestResponse> requests) {
    public record Code(
            UUID publicId, ServiceObjectQrCode.Status status, UUID previousPublicId,
            OffsetDateTime generatedAt, UUID generatedByUserId,
            OffsetDateTime confirmedAt, UUID confirmedByUserId,
            OffsetDateTime revokedAt, UUID revokedByUserId
    ) {
        public static Code from(ServiceObjectQrCode code) {
            var previous = code.getPreviousCode();
            return new Code(code.getPublicId(), code.getStatus(), previous == null ? null : previous.getPublicId(),
                    code.getGeneratedAt(), userId(code.getGeneratedByUser()),
                    code.getConfirmedAt(), userId(code.getConfirmedByUser()),
                    code.getRevokedAt(), userId(code.getRevokedByUser()));
        }

        private static UUID userId(UserAccount user) {
            return user == null ? null : user.getId();
        }
    }
}
