package serwio.asset.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import serwio.asset.dto.QrCodeResolutionResponse;
import serwio.asset.service.QrCodeScanService;

@RestController
@RequestMapping("/api/qr-codes")
@RequiredArgsConstructor
public class QrCodeController {
    private final QrCodeScanService scanner;

    @GetMapping("/{publicId}")
    public QrCodeResolutionResponse resolve(@PathVariable UUID publicId) {
        return scanner.resolve(publicId);
    }
}
