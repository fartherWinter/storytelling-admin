package com.chennian.storytelling.admin.operations;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

/**
 * Read-only evidence endpoints. Existing mutation endpoints and permission
 * boundaries stay unchanged; these endpoints only assemble persisted facts.
 */
@RestController
@Profile({"acceptance", "business"})
@RequiredArgsConstructor
public class TraceController {
    private final TraceQueries traces;

    @GetMapping("/erp/qms/trace/{code}")
    @SaCheckPermission("erp:qms:view")
    public ServerResponseEntity<?> quality(@PathVariable String code) {
        return success(traces.quality(code));
    }

    @GetMapping("/erp/mfg/trace/{jobId}")
    @SaCheckPermission(value = {"erp:mfg:jobs", "erp:mfg:plan"}, mode = SaMode.OR)
    public ServerResponseEntity<?> production(@PathVariable String jobId) {
        return success(traces.production(jobId));
    }

    @GetMapping("/erp/accounting/sources/production/{jobId}")
    @SaCheckPermission(value = {"erp:accounting:cost", "erp:mfg:jobs"}, mode = SaMode.OR)
    public ServerResponseEntity<?> productionSources(@PathVariable String jobId) {
        var trace = traces.production(jobId);
        return success(trace);
    }
}
