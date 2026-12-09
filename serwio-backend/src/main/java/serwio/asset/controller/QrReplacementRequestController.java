package serwio.asset.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import serwio.asset.dto.QrHistoryResponse;
import serwio.asset.dto.QrReplacementRequestInput;
import serwio.asset.dto.QrReplacementRequestResponse;
import serwio.asset.service.QrReplacementReadService;
import serwio.asset.service.QrReplacementRequestService;

@RestController
@RequestMapping("/api/service-objects/{id}")
@RequiredArgsConstructor
public class QrReplacementRequestController {
    private final QrReplacementRequestService requests;
    private final QrReplacementReadService replacementRead;

    @PostMapping("/qr-replacement-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public QrReplacementRequestResponse create(@PathVariable UUID id,
                                                @Valid @RequestBody(required = false) QrReplacementRequestInput input) {
        return requests.request(id, input == null ? null : input.description());
    }

    @GetMapping("/qr-history")
    public QrHistoryResponse history(@PathVariable UUID id) {
        return replacementRead.history(id);
    }
}
