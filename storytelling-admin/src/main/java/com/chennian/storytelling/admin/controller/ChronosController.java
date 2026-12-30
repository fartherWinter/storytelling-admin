package com.chennian.storytelling.admin.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.service.inventory.InventoryLedger;
import com.chennian.storytelling.service.inventory.Scenarios;
import com.chennian.storytelling.service.inventory.TransferPlans;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.List;

@RestController
@RequestMapping("/erp")
public class ChronosController {
    private final InventoryLedger ledger;
    private final Scenarios scenarios;
    private final TransferPlans plans;
    private final RestClient workflow;
    private final ObjectMapper json;

    public ChronosController(InventoryLedger ledger, Scenarios scenarios, TransferPlans plans,
                             @Value("${WORKFLOW_PORT:18083}") int port, ObjectMapper json) {
        this.ledger = ledger;
        this.scenarios = scenarios;
        this.plans = plans;
        this.json = json;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(6000);
        workflow = RestClient.builder().baseUrl("http://127.0.0.1:" + port + "/workflow/transfer-approvals")
                .requestFactory(factory).build();
    }

    @SaCheckPermission("erp:inventory:list")
    @GetMapping("/inventory/timeline")
    public ServerResponseEntity<?> timeline(@RequestParam long productId, @RequestParam(required=false) Long warehouseId,
            @RequestParam(required=false) LocalDateTime from, @RequestParam(required=false) LocalDateTime to) {
        return ServerResponseEntity.success(ledger.timeline(productId, warehouseId, from, to, Long.MAX_VALUE));
    }

    @SaCheckPermission("erp:inventory:list")
    @GetMapping("/inventory/replay")
    public ServerResponseEntity<?> replay(@RequestParam long productId, @RequestParam(required=false) Long revision,
                                          jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("X-Replay-Thread", Thread.currentThread().isVirtual() ? "virtual" : "platform");
        return ServerResponseEntity.success(ledger.replay(productId, revision));
    }

    @SaCheckPermission("erp:planning:run")
    @PostMapping("/simulations")
    public ServerResponseEntity<?> scenario(@RequestBody Scenarios.Input input) {
        return ServerResponseEntity.success(scenarios.create(SecurityUtils.getUserId(), input));
    }

    @SaCheckPermission("erp:inventory:list")
    @GetMapping("/simulations")
    public ServerResponseEntity<?> history(@RequestParam long productId) {
        return ServerResponseEntity.success(scenarios.history(SecurityUtils.getUserId(), productId));
    }

    public record Proposal(int quantity) {}

    @SaCheckPermission("erp:planning:run")
    @PostMapping("/simulations/{id}/branches")
    public ServerResponseEntity<?> branch(@PathVariable UUID id, @RequestBody Proposal body) {
        return ServerResponseEntity.success(scenarios.branch(SecurityUtils.getUserId(), id.toString(), body.quantity()));
    }

    @SaCheckPermission("erp:inventory:list")
    @GetMapping("/simulations/{id}/compare")
    public ServerResponseEntity<?> compare(@PathVariable UUID id) {
        return ServerResponseEntity.success(scenarios.compare(SecurityUtils.getUserId(), id.toString()));
    }

    @SaCheckPermission("erp:inventory:list")
    @GetMapping("/simulations/{id}/branches/{branchId}/review")
    public ServerResponseEntity<?> review(@PathVariable UUID id, @PathVariable UUID branchId) {
        return ServerResponseEntity.success(scenarios.review(SecurityUtils.getUserId(), id.toString(), branchId.toString()));
    }

    @SaCheckPermission("erp:inventory:transfer")
    @GetMapping("/workbench/transfers")
    public ServerResponseEntity<?> transferQueue(@RequestHeader("token") String token,
            @RequestParam(defaultValue="ALL") String state, @RequestParam(defaultValue="") String keyword,
            @RequestParam(defaultValue="1") int current, @RequestParam(defaultValue="20") int size) {
        if (size<1 || size>100 || current<1 || keyword.length()>100) throw new ServiceException("查询参数不正确");
        long actor = SecurityUtils.getUserId();
        String cursor = "";
        try {
            while (true) {
                var ids = plans.awaiting(actor,cursor);
                if(ids.isEmpty()) break;
                var response = workflow.post().uri("/states").header("token",token).body(ids).retrieve().body(JsonNode.class);
                if(response==null || !"200".equals(response.path("code").asText()) || !response.path("data").isArray())
                    throw new ServiceException("无法读取调拨审批结果");
                plans.updateReviews(actor,List.of(json.convertValue(response.path("data"),TransferPlans.Review[].class)));
                cursor = ids.getLast();
                if(ids.size()<100) break;
            }
        } catch(RestClientException ex) {
            throw new ServiceException("审批服务暂时不可用，请稍后刷新");
        }
        return ServerResponseEntity.success(plans.page(actor,state,keyword.strip(),current,size));
    }

    @SaCheckPermission("erp:inventory:transfer")
    @PostMapping("/transfer-plans")
    public ServerResponseEntity<?> draft(@RequestBody TransferPlans.Draft draft) {
        return ServerResponseEntity.success(plans.create(SecurityUtils.getUserId(), draft));
    }

    @SaCheckPermission("erp:inventory:transfer")
    @GetMapping("/transfer-plans")
    public ServerResponseEntity<?> mine() {
        return ServerResponseEntity.success(plans.mine(SecurityUtils.getUserId()));
    }

    @SaCheckPermission("erp:inventory:transfer")
    @GetMapping("/transfer-plans/{id}")
    public ServerResponseEntity<?> get(@PathVariable UUID id) {
        return ServerResponseEntity.success(plans.get(SecurityUtils.getUserId(), id.toString()));
    }

    @SaCheckPermission("erp:inventory:transfer")
    @PostMapping("/transfer-plans/{id}/submit")
    public ServerResponseEntity<?> submit(@PathVariable UUID id, @RequestHeader("token") String token) {
        plans.freeze(SecurityUtils.getUserId(), id.toString());
        return ServerResponseEntity.success(approval(id, token, true));
    }

    @SaCheckPermission("erp:inventory:transfer")
    @PostMapping("/transfer-plans/{id}/execute")
    public ServerResponseEntity<?> execute(@PathVariable UUID id, @RequestHeader("token") String token) {
        var plan = plans.get(SecurityUtils.getUserId(), id.toString());
        if ("EXECUTED".equals(plan.state())) return ServerResponseEntity.success(plan);
        var result = approval(id, token, false);
        if (!"APPROVED".equals(result.path("state").asText())) throw new ServiceException("尚未通过审批");
        var snapshot = json.convertValue(result.path("plan"), TransferPlans.Plan.class);
        if (!plan.id().equals(snapshot.id()) || plan.ownerId() != snapshot.ownerId()) throw new ServiceException("审批记录不匹配");
        return ServerResponseEntity.success(plans.execute(snapshot, SecurityUtils.getUserName()));
    }

    private JsonNode approval(UUID id, String token, boolean submit) {
        try {
            var call = submit ? workflow.post() : workflow.get();
            var response = call.uri("/{id}", id).header("token", token).retrieve().body(JsonNode.class);
            if (response != null && "200".equals(response.path("code").asText())) return response.path("data");
        } catch (RestClientException unavailable) {
            throw new ServiceException("无法确认审批结果，请稍后重试同一方案");
        }
        throw new ServiceException("审批状态不可用");
    }
}
