package com.chennian.storytelling.admin.trade;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.*;
import static com.chennian.storytelling.admin.trade.TradeOrders.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"acceptance", "business"})
@RequestMapping("/erp/trade")
public class TradeController {
    private final TradeQueries queries;
    private final TradeOrders orders;
    private final Reservations reservations;
    private final TradeLedger ledger;
    private final RestClient workflow;
    private final ObjectMapper json;

    public TradeController(TradeQueries queries,TradeOrders orders,TradeLedger ledger,ObjectMapper json, Reservations reservations,
                           @Value("${WORKFLOW_PORT:18083}") int port) {
        this.reservations=reservations; this.queries=queries; this.orders=orders; this.ledger=ledger; this.json=json;
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(8000);
        workflow=RestClient.builder().baseUrl("http://127.0.0.1:"+port+"/workflow/trade-approvals")
                .requestFactory(factory).build();
    }

    private static long actor() { return SecurityUtils.getUserId(); }
    private static void view(Kind kind) {
        StpUtil.checkPermission(kind==Kind.PURCHASE?"erp:purchase:list":"erp:sales:list");
    }

    @GetMapping("/summary")
    public ServerResponseEntity<?> summary() {
        Set<String> allowed=new HashSet<>();
        for (var grant:List.of("erp:purchase:list","erp:sales:list","erp:trade:review","erp:settlement:list"))
            if (StpUtil.hasPermission(grant)) allowed.add(grant);
        if (allowed.isEmpty()) StpUtil.checkPermission("erp:purchase:list");
        return success(queries.summary(actor(),allowed));
    }

    @SaCheckPermission("erp:inventory:list")
    @GetMapping("/schedule")
    public ServerResponseEntity<?> schedule(@RequestParam long productId) {
        return success(queries.schedule(productId));
    }

    @GetMapping("/{kind}/options")
    public ServerResponseEntity<?> options(@PathVariable Kind kind,@RequestParam(defaultValue="") String keyword,
            @RequestParam(required=false) Long productId,@RequestParam(required=false) Long partnerId) {
        view(kind);
        return success(queries.options(kind,keyword,productId,partnerId,StpUtil.hasPermission("erp:trade:edit")));
    }

    @SaCheckPermission("erp:purchase:list")
    @GetMapping("/requests")
    public ServerResponseEntity<?> requests() { return success(queries.requests()); }

    @SaCheckPermission("erp:purchase:request")
    @PostMapping("/requests")
    public ServerResponseEntity<?> request(@RequestBody TradeOrders.Request request) {
        return success(orders.request(request,actor()));
    }

    @GetMapping("/{kind}/orders")
    public ServerResponseEntity<?> list(@PathVariable Kind kind,@RequestParam(defaultValue="") String state,
            @RequestParam(defaultValue="") String keyword,@RequestParam(required=false) Long partnerId,
            @RequestParam(defaultValue="1") int current) {
        view(kind);
        if ("REVIEW".equals(state)) StpUtil.checkPermission("erp:trade:review");
        return success(queries.list(kind,state,keyword,partnerId,current,false,actor()));
    }

    @GetMapping("/{kind}/partners/{id}")
    public ServerResponseEntity<?> history(@PathVariable Kind kind,@PathVariable long id) {
        view(kind);
        return success(queries.history(kind,id));
    }

    @GetMapping("/{kind}/orders/{id}")
    public ServerResponseEntity<?> detail(@PathVariable Kind kind,@PathVariable UUID id) {
        view(kind);
        return success(queries.detail(kind,id.toString(),actor(),StpUtil.hasPermission("erp:settlement:list"),
                StpUtil.hasPermission("erp:customer:list")));
    }

    @SaCheckPermission("erp:trade:edit")
    @PostMapping("/{kind}/orders")
    public ServerResponseEntity<?> save(@PathVariable Kind kind,@RequestBody Draft draft) {
        view(kind);
        return success(orders.save(kind,draft,actor()));
    }

    @SaCheckPermission("erp:trade:edit")
    @GetMapping("/frozen/{id}/{revision}")
    public ServerResponseEntity<?> frozen(@PathVariable UUID id,@PathVariable int revision) {
        return success(orders.frozen(id.toString(),revision,actor()));
    }

    @SaCheckPermission("erp:trade:edit")
    @PostMapping("/{kind}/orders/{id}/{revision}/submit")
    public ServerResponseEntity<?> submit(@PathVariable Kind kind,@PathVariable UUID id,@PathVariable int revision,
            @RequestHeader("token") String token) {
        view(kind);
        orders.freeze(kind,id.toString(),revision,actor());
        return approval(kind,id,revision,token,"submit",null);
    }

    @SaCheckPermission("erp:trade:review")
    @PostMapping("/{kind}/orders/{id}/{revision}/decision")
    public ServerResponseEntity<?> decide(@PathVariable Kind kind,@PathVariable UUID id,@PathVariable int revision,
            @RequestBody Decision decision,@RequestHeader("token") String token) {
        view(kind);
        var order=orders.order(id.toString(),kind,false);
        check(order.ownerId()!=actor(),"不能审核自己提交的单据");
        check(order.revision()==revision,"此版本已过期");
        check(decision.approved() || !text(decision.comment(),500).isEmpty(),"请填写驳回原因");
        return approval(kind,id,revision,token,"decision",decision);
    }

    @PostMapping("/{kind}/orders/{id}/{revision}/sync")
    public ServerResponseEntity<?> sync(@PathVariable Kind kind,@PathVariable UUID id,@PathVariable int revision,
            @RequestHeader("token") String token) {
        view(kind);
        return approval(kind,id,revision,token,"sync",null);
    }

    // Never hold an Admin transaction open while Workflow fetches the frozen document.
    private ServerResponseEntity<?> approval(Kind kind,UUID id,int version,String token,String action,Decision decision) {
        try {
            var call="sync".equals(action)? workflow.get().uri("/{id}/{version}",id,version)
                    : workflow.post().uri("/{id}/{version}"+(decision==null?"":"/decision"),id,version)
                    .body(decision==null?Map.of():decision);
            var response=call.header("token",token).retrieve().body(JsonNode.class);
            check(response!=null && "200".equals(response.path("code").asText()),"审批未完成，请同步状态");
            return success(orders.sync(kind,id.toString(),version,json.convertValue(response.path("data"),Sync.class)));
        } catch (RestClientException error) {
            throw new ServiceException("审批服务未返回结果，请同步状态或重试原操作");
        }
    }

    @SaCheckPermission("erp:trade:edit")
    @PostMapping("/{kind}/orders/{id}/close")
    public ServerResponseEntity<?> close(@PathVariable Kind kind,@PathVariable UUID id,@RequestBody Version version) {
        view(kind);
        if(kind==Kind.SALE)return success(reservations.close(id.toString(),version,actor(),SecurityUtils.getUserName()));
        return success(orders.close(kind,id.toString(),version,actor()));
    }

    @SaCheckPermission("erp:trade:fulfill")
    @PostMapping("/{kind}/orders/{id}/{action:fulfill|return}")
    public ServerResponseEntity<?> move(@PathVariable Kind kind,@PathVariable UUID id,@PathVariable String action,
                                       @RequestBody TradeLedger.Batch batch) {
        view(kind);
        return success(ledger.move(kind,id.toString(),batch,"return".equals(action),actor(),SecurityUtils.getUserName()));
    }

    @SaCheckPermission("erp:settlement:list")
    @GetMapping("/settlements")
    public ServerResponseEntity<?> settlements(@RequestParam(required=false) Kind kind,@RequestParam(defaultValue="") String state,
            @RequestParam(defaultValue="") String keyword,@RequestParam(required=false) Long partnerId,
            @RequestParam(defaultValue="1") int current) {
        if ("REVIEW".equals(state)) StpUtil.checkPermission("erp:trade:review");
        return success(queries.list(kind,state,keyword,partnerId,current,true,actor()));
    }

    @SaCheckPermission("erp:settlement:list")
    @GetMapping("/settlements/{id}")
    public ServerResponseEntity<?> account(@PathVariable UUID id) {
        return success(queries.detail(null,id.toString(),actor(),true,false));
    }

    @SaCheckPermission("erp:settlement:post")
    @PostMapping("/settlements/{id}")
    public ServerResponseEntity<?> pay(@PathVariable UUID id,@RequestBody TradeLedger.Payment payment) {
        return success(ledger.pay(id.toString(),payment,actor(),SecurityUtils.getUserName()));
    }
}
