package com.chennian.storytelling.admin.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.service.inventory.DemandCatalogue;
import com.chennian.storytelling.service.inventory.Replenishment;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/erp/planning")
public class PlanningController {
    private final DemandCatalogue catalogue;
    private final Replenishment planning;

    @GetMapping("/alerts")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> alerts(@RequestParam(required=false) Long targetId, @RequestParam(required=false) Long productId,
            @RequestParam(defaultValue="") String keyword, @RequestParam(defaultValue="1") int current,
            @RequestParam(defaultValue="20") int size) {
        return ServerResponseEntity.success(catalogue.positions(true,targetId,null,productId,keyword,current,size));
    }

    @GetMapping("/items")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> items(@RequestParam long targetId, @RequestParam long sourceId,
            @RequestParam(required=false) Long productId, @RequestParam(defaultValue="") String keyword,
            @RequestParam(defaultValue="1") int current, @RequestParam(defaultValue="20") int size) {
        return ServerResponseEntity.success(catalogue.positions(false,targetId,sourceId,productId,keyword,current,size));
    }

    @GetMapping("/skus")
    @SaCheckPermission("erp:planning:map")
    public ServerResponseEntity<?> skus(@RequestParam(defaultValue="") String keyword) {
        return ServerResponseEntity.success(catalogue.skus(keyword));
    }

    @GetMapping("/mappings")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> mappings(@RequestParam long productId,@RequestParam long targetId) {
        return ServerResponseEntity.success(catalogue.mappings(productId,targetId));
    }

    @PostMapping("/mappings")
    @SaCheckPermission("erp:planning:map")
    public ServerResponseEntity<?> map(@RequestBody DemandCatalogue.Mapping mapping) {
        catalogue.map(SecurityUtils.getUserId(),mapping);
        return ServerResponseEntity.success(true);
    }

    public record EndDate(LocalDate until) {}
    @PostMapping("/mappings/{id}/end")
    @SaCheckPermission("erp:planning:map")
    public ServerResponseEntity<?> end(@PathVariable long id,@RequestBody EndDate body) {
        catalogue.end(id,body.until());
        return ServerResponseEntity.success(true);
    }

    @GetMapping("/snapshot")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> snapshot(@RequestParam long mappingId,@RequestParam long productId,@RequestParam long targetId) {
        return ServerResponseEntity.success(catalogue.snapshot(mappingId,productId,targetId));
    }

    @GetMapping("/schedule")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> schedule(@RequestParam long productId,@RequestParam long sourceId,@RequestParam long targetId) {
        return ServerResponseEntity.success(planning.schedule(productId,sourceId,targetId));
    }

    @PostMapping("/runs")
    @SaCheckPermission("erp:planning:run")
    public ServerResponseEntity<?> run(@RequestBody Replenishment.Run run) {
        return ServerResponseEntity.success(planning.run(SecurityUtils.getUserId(),run));
    }

    @GetMapping("/runs/{id}")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> detail(@PathVariable UUID id) {
        return ServerResponseEntity.success(planning.detail(SecurityUtils.getUserId(),id.toString()));
    }

    @GetMapping("/batches")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> batches() {
        return ServerResponseEntity.success(planning.batches(SecurityUtils.getUserId()));
    }

    @GetMapping("/batches/{key}")
    @SaCheckPermission("erp:inventory:list")
    public ServerResponseEntity<?> batch(@PathVariable UUID key) {
        return ServerResponseEntity.success(planning.batch(SecurityUtils.getUserId(),key.toString()));
    }
}
