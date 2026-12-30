package com.chennian.storytelling.workflow.config;

import com.chennian.storytelling.workflow.exception.WorkflowException.PermissionException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.TaskService;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Map;

/** Managed approvals must update the engine, form revisions and audit log together. */
@Configuration
@Profile({"acceptance", "business"})
@RequiredArgsConstructor
public class ManagedApprovalGuard implements WebMvcConfigurer, HandlerInterceptor {
    private final JdbcTemplate jdbc;
    private final TaskService tasks;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/workflow/**")
                .excludePathPatterns("/workflow/approval/**", "/workflow/transfer-approvals/**","/workflow/trade-approvals/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("GET".equals(request.getMethod())) return true;
        @SuppressWarnings("unchecked")
        var vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String instance = vars.get("processInstanceId");
        String form = vars.get("formId");
        if ("twoLevelApproval".equals(request.getParameter("processDefinitionKey"))
                || "inventoryTransfer".equals(request.getParameter("processDefinitionKey"))
                || "tradeReview".equals(request.getParameter("processDefinitionKey"))
                || "twoLevelForm".equals(vars.get("templateId"))
                || "twoLevelApproval".equals(vars.get("formDefinitionId"))
                || (instance != null && managed(instance))
                || (form != null && jdbc.queryForObject("select count(*) from wf_approval where form_id=?", Long.class, form) > 0)) {
            throw new PermissionException("两级审批请使用审批工作台操作");
        }
        String id = vars.getOrDefault("taskId", request.getParameter("taskId"));
        if (id != null) checkTask(request, id);
        String[] ids = request.getParameterValues("taskIds");
        if (ids != null) {
            for (String group : ids) {
                for (String taskId : group.split(",")) checkTask(request, taskId.strip());
            }
        }
        return true;
    }

    private boolean managed(String instanceId) {
        return jdbc.queryForObject("select count(*) from wf_approval where instance_id=?", Long.class, instanceId) > 0
                || jdbc.queryForObject("select count(*) from wf_transfer_approval where instance_id=?", Long.class, instanceId) > 0
                || jdbc.queryForObject("select count(*) from wf_trade_approval where instance_id=?", Long.class, instanceId) > 0;
    }

    private void checkTask(HttpServletRequest request, String id) {
        var task = tasks.createTaskQuery().taskId(id).singleResult();
        if (task == null) return;
        if (managed(task.getProcessInstanceId())) throw new PermissionException("两级审批请使用审批工作台操作");
        String actor = request.getUserPrincipal().getName();
        if (!actor.equals(task.getAssignee()) && !(request.getRequestURI().endsWith("/claim")
                && tasks.createTaskQuery().taskId(id).taskCandidateUser(actor).count() == 1)) {
            throw new PermissionException("仅当前处理人可操作任务");
        }
    }
}
