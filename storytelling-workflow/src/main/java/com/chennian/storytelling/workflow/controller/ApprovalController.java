package com.chennian.storytelling.workflow.controller;

import com.chennian.storytelling.workflow.dto.WorkflowResponseDTO;
import com.chennian.storytelling.workflow.service.WorkflowService;
import com.chennian.storytelling.workflow.service.impl.ApprovalService;
import com.chennian.storytelling.workflow.service.impl.ApprovalService.Assignment;
import com.chennian.storytelling.workflow.service.impl.ApprovalService.Decision;
import com.chennian.storytelling.workflow.service.impl.ApprovalService.Submission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.Map;

@RestController
@Profile({"acceptance", "business"})
@RequestMapping("/workflow/approval")
@RequiredArgsConstructor
public class ApprovalController {
    private final ApprovalService service;
    private final WorkflowService workflow;

    @PostMapping("/deploy")
    public WorkflowResponseDTO deploy(Authentication user) {
        return WorkflowResponseDTO.success(service.deploy(user.getName()));
    }

    @PostMapping("/start")
    public WorkflowResponseDTO start(@Valid @RequestBody Submission input, Authentication user) {
        return WorkflowResponseDTO.success(service.start(input, user.getName()));
    }

    @GetMapping("/list")
    public WorkflowResponseDTO list(Authentication user) {
        return WorkflowResponseDTO.success(Map.of("items", service.list(user.getName(), admin(user)),
                "userId", user.getName(), "admin", admin(user), "deployed", service.deployed()));
    }

    @GetMapping("/{id}")
    public WorkflowResponseDTO get(@PathVariable String id, Authentication user) {
        return WorkflowResponseDTO.success(service.get(id, user.getName(), admin(user)));
    }

    @GetMapping(value = "/{id}/diagram", produces = "image/png")
    public byte[] diagram(@PathVariable String id, Authentication user) throws IOException {
        service.get(id, user.getName(), admin(user));
        try (var image = workflow.getProcessDiagram(id)) {
            return image.readAllBytes();
        }
    }

    @PostMapping("/task/{taskId}")
    public WorkflowResponseDTO decide(@PathVariable String taskId, @Valid @RequestBody Decision input, Authentication user) {
        return WorkflowResponseDTO.success(service.decide(taskId, user.getName(), input));
    }

    @PostMapping("/task/{taskId}/resubmit")
    public WorkflowResponseDTO resubmit(@PathVariable String taskId, @Valid @RequestBody Submission input, Authentication user) {
        return WorkflowResponseDTO.success(service.resubmit(taskId, user.getName(), input));
    }

    @PostMapping("/task/{taskId}/transfer")
    public WorkflowResponseDTO transfer(@PathVariable String taskId, @Valid @RequestBody Assignment input, Authentication user) {
        return WorkflowResponseDTO.success(service.assign(taskId, user.getName(), input, false));
    }

    @PostMapping("/task/{taskId}/delegate")
    public WorkflowResponseDTO delegate(@PathVariable String taskId, @Valid @RequestBody Assignment input, Authentication user) {
        return WorkflowResponseDTO.success(service.assign(taskId, user.getName(), input, true));
    }

    @PostMapping("/{id}/suspend")
    public WorkflowResponseDTO suspend(@PathVariable String id, Authentication user) {
        return WorkflowResponseDTO.success(service.suspend(id, user.getName(), true));
    }

    @PostMapping("/{id}/resume")
    public WorkflowResponseDTO resume(@PathVariable String id, Authentication user) {
        return WorkflowResponseDTO.success(service.suspend(id, user.getName(), false));
    }

    private boolean admin(Authentication user) {
        return user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("workflow:admin"));
    }
}
