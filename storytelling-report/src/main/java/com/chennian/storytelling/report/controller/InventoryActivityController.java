package com.chennian.storytelling.report.controller;

import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.report.service.InventoryProjection;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile({"acceptance", "business"})
@RequiredArgsConstructor
public class InventoryActivityController {
    private final InventoryProjection projection;

    @GetMapping("/api/inventory-activity/pending")
    public ServerResponseEntity<?> pending() {
        return ServerResponseEntity.success(projection.pending());
    }

    @GetMapping("/api/inventory-activity")
    public ServerResponseEntity<?> activity() {
        return ServerResponseEntity.success(projection.activity());
    }
}
