package serwio.asset.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import serwio.asset.dto.DevicePanelResponse;
import serwio.asset.service.DevicePanelService;

@RestController
@RequestMapping("/api/service-objects")
@RequiredArgsConstructor
public class DevicePanelController {
    private final DevicePanelService panels;

    @GetMapping("/{id}/panel")
    public DevicePanelResponse get(@PathVariable UUID id) {
        return panels.get(id);
    }
}
