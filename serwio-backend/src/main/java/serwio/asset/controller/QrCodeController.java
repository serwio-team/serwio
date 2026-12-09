package serwio.asset.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import serwio.asset.dto.QrCodeResolutionResponse;
import serwio.asset.dto.QrCodeStatusResponse;
import serwio.asset.dto.QrReplacementResponse;
import serwio.asset.service.QrCodeScanService;
import serwio.asset.service.ServiceObjectQrCodeService;

@RestController
@RequestMapping("/api/qr-codes")
@RequiredArgsConstructor
public class QrCodeController {
    private final QrCodeScanService scanner;
    private final ServiceObjectQrCodeService qrCodes;

    @GetMapping("/{publicId}")
    public QrCodeResolutionResponse resolve(@PathVariable UUID publicId) {
        return scanner.resolve(publicId);
    }

    @PostMapping("/{publicId}/confirm")
    public QrCodeStatusResponse confirmApplication(@PathVariable UUID publicId) {
        return qrCodes.confirmApplication(publicId);
    }

    @PostMapping("/{publicId}/replace")
    public QrReplacementResponse replace(@PathVariable UUID publicId) {
        return qrCodes.replace(publicId);
    }
}
