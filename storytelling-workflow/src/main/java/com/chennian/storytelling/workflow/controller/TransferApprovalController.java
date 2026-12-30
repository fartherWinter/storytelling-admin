package com.chennian.storytelling.workflow.controller;

import com.chennian.storytelling.workflow.dto.WorkflowResponseDTO;
import com.chennian.storytelling.workflow.service.impl.TransferApproval;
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
@Profile("acceptance")
@RequestMapping("/workflow/transfer-approvals")
public class TransferApprovalController {
    private final TransferApproval service;
    private final RestClient admin;

    public TransferApprovalController(TransferApproval service, @Value("${workflow.admin-base-url}") String baseUrl) {
        this.service = service;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        admin = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @PostMapping("/{id}")
    public WorkflowResponseDTO submit(@PathVariable UUID id, Authentication actor, @RequestHeader("token") String token) {
        var response = admin.get().uri("/erp/transfer-plans/{id}", id).header("token", token).retrieve().body(JsonNode.class);
        if (response == null || !"200".equals(response.path("code").asText())) throw new IllegalArgumentException("无法读取方案");
        return WorkflowResponseDTO.success(service.submit(id.toString(), actor.getName(), response.path("data")));
    }

    @GetMapping("/inbox")
    public WorkflowResponseDTO inbox(Authentication actor) {
        return WorkflowResponseDTO.success(service.inbox(actor.getName()));
    }

    @GetMapping("/mine")
    public WorkflowResponseDTO mine(Authentication actor) {
        return WorkflowResponseDTO.success(service.mine(actor.getName()));
    }

    @GetMapping("/{id}")
    public WorkflowResponseDTO status(@PathVariable UUID id, Authentication actor) {
        return WorkflowResponseDTO.success(service.status(id.toString(), actor.getName()));
    }

    public record Decision(@NotNull Boolean approved, @Size(max=500) String comment) {}

    @PostMapping("/{id}/decision")
    public WorkflowResponseDTO decide(@PathVariable UUID id, Authentication actor, @Valid @RequestBody Decision input) {
        return WorkflowResponseDTO.success(service.decide(id.toString(), actor.getName(), input.approved(), input.comment()));
    }
}
