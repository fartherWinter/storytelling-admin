package com.chennian.storytelling.workflow.controller;

import com.chennian.storytelling.workflow.dto.WorkflowResponseDTO;
import com.chennian.storytelling.workflow.service.impl.TradeApproval;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import java.util.UUID;

@RestController
@Profile({"acceptance", "business"})
@RequestMapping("/workflow/trade-approvals/{orderId}/{revision}")
public class TradeApprovalController {
    private final TradeApproval approvals;
    private final RestClient admin;

    public TradeApprovalController(TradeApproval approvals, @Value("${workflow.admin-base-url}") String url) {
        this.approvals = approvals;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        admin = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    @PostMapping
    public WorkflowResponseDTO submit(@PathVariable UUID orderId, @PathVariable int revision,
            Authentication actor, @RequestHeader("token") String token) {
        var response = admin.get().uri("/erp/trade/frozen/{id}/{revision}", orderId, revision)
                .header("token", token).retrieve().body(JsonNode.class);
        if (response == null || !"200".equals(response.path("code").asText()))
            throw new IllegalArgumentException("无法读取冻结单据");
        return WorkflowResponseDTO.success(approvals.submit(orderId.toString(), revision, actor.getName(), response.path("data")));
    }

    @GetMapping
    public WorkflowResponseDTO status(@PathVariable UUID orderId, @PathVariable int revision) {
        return WorkflowResponseDTO.success(approvals.get(orderId.toString(), revision));
    }

    public record Decision(@NotNull Boolean approved, @Size(max=500) String comment) {}
    @PostMapping("/decision")
    public WorkflowResponseDTO decide(@PathVariable UUID orderId, @PathVariable int revision, Authentication actor,
                                       @Valid @RequestBody Decision decision) {
        return WorkflowResponseDTO.success(approvals.decide(orderId.toString(), revision, actor.getName(),
                decision.approved(), decision.comment()));
    }
}
