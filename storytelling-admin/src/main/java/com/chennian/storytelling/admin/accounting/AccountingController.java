package com.chennian.storytelling.admin.accounting;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.chennian.storytelling.admin.accounting.BookService.*;
import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile({"acceptance","business"})
@RequestMapping("/erp/accounting")
@RequiredArgsConstructor
@Transactional
public class AccountingController {
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final BookService books;
    private final TradePosting posting;
    private final CashService cash;
    private final AssetLedger assets;
    private final BudgetService budgets;
    private final Statements statements;
    private final Reconciliation reconciliation;
    public record Tx<T>(UUID id,T data) {}
    private static long actor() {return SecurityUtils.getUserId();}

    // Claim and execute in the same local transaction. A retry after a timeout cannot repeat the posting.
    private ServerResponseEntity<?> write(Tx<?> tx,String action,Runnable work) {
        require(tx!=null && tx.id!=null && tx.data!=null,"请填写业务编号及内容");
        var payload=mapper.valueToTree(tx.data).toString();
        require(payload.getBytes(StandardCharsets.UTF_8).length<=65535,"内容超过单次提交上限，请分批提交");
        books.lock();
        var previous=db.queryForList("SELECT actor,operation,payload FROM erp_fin_request WHERE id=? FOR UPDATE",tx.id.toString());
        if(previous.isEmpty()) {
            db.update("INSERT INTO erp_fin_request(id,actor,operation,payload) VALUES(?,?,?,?)",tx.id.toString(),actor(),action,payload);
            work.run();
        } else {
            var r=previous.getFirst();
            require(actor()==number(r.get("actor")) && action.equals(r.get("operation")) && payload.equals(r.get("payload")),
                    "该业务编号已用于其他操作");
        }
        return success(tx.id);
    }
    @GetMapping("/settings")
    @SaCheckPermission(value={"erp:accounting:book","erp:accounting:cost","erp:accounting:cash","erp:accounting:bank",
            "erp:accounting:invoice","erp:accounting:asset","erp:accounting:budget","erp:accounting:voucher","erp:accounting:ledger",
            "erp:accounting:period","erp:accounting:statements"},mode=SaMode.OR)
    public ServerResponseEntity<?> settings() {return success(books.settings());}

    @GetMapping("/openings") @SaCheckPermission("erp:accounting:book")
    public ServerResponseEntity<?> opening() {
        return success(Map.of("positions",books.positions(false),"orders",books.openItems(false),
                "snapshot",db.queryForList("SELECT * FROM erp_fin_open_item ORDER BY order_no")));
    }
    @PostMapping("/openings") @SaCheckPermission("erp:accounting:configure")
    public ServerResponseEntity<?> open(@RequestBody Tx<Opening> tx) {return write(tx,"open",()->books.open(tx.data,actor()));}
    @PostMapping("/accounts") @SaCheckPermission("erp:accounting:configure")
    public ServerResponseEntity<?> account(@RequestBody Tx<Account> tx) {return write(tx,"account",()->books.account(tx.data));}
    @PostMapping("/centers") @SaCheckPermission("erp:accounting:configure")
    public ServerResponseEntity<?> center(@RequestBody Tx<Center> tx) {return write(tx,"center",()->books.center(tx.data));}
    @GetMapping("/costs") @SaCheckPermission("erp:accounting:cost")
    public ServerResponseEntity<?> costs(@RequestParam String period) {
        return success(posting.overview(period,StpUtil.hasPermission("erp:settlement:list")));
    }
    @GetMapping("/pending-sources")
    @SaCheckPermission({"erp:accounting:cost","erp:settlement:list"})
    public ServerResponseEntity<?> pendingSources(){return success(reconciliation.pending());}
    @GetMapping("/sources/{orderId}")
    @SaCheckPermission({"erp:settlement:list","erp:accounting:cost","erp:accounting:voucher","erp:accounting:cash"})
    public ServerResponseEntity<?> sources(@PathVariable UUID orderId){return success(reconciliation.trace(orderId.toString()));}
    @PostMapping("/sync") @SaCheckPermission("erp:accounting:sync")
    public ServerResponseEntity<?> sync(@RequestBody Tx<Map<Long, BigDecimal>> tx) {return write(tx,"sync",()->posting.sync(tx.data,actor()));}

    @GetMapping("/funds") @SaCheckPermission("erp:accounting:cash")
    public ServerResponseEntity<?> funds() {return success(cash.cash());}
    @PostMapping("/funds") @SaCheckPermission("erp:accounting:pay")
    public ServerResponseEntity<?> pay(@RequestBody Tx<CashService.Payment> tx) {
        return write(tx,"payment",()->cash.pay(tx.id,tx.data,actor(),SecurityUtils.getUserName()));
    }
    @PostMapping("/allocations") @SaCheckPermission("erp:accounting:pay")
    public ServerResponseEntity<?> apply(@RequestBody Tx<CashService.Apply> tx) {
        return write(tx,"apply",()->cash.apply(tx.id,tx.data,actor(),SecurityUtils.getUserName()));
    }
    @GetMapping("/bank") @SaCheckPermission("erp:accounting:bank")
    public ServerResponseEntity<?> bank() {return success(cash.bank());}
    @PostMapping("/bank/import") @SaCheckPermission("erp:accounting:pay")
    public ServerResponseEntity<?> bankImport(@RequestBody Tx<List<CashService.BankRow>> tx) {
        return write(tx,"import",()->cash.importBank(tx.data));
    }
    @PostMapping("/bank/match") @SaCheckPermission("erp:accounting:pay")
    public ServerResponseEntity<?> match(@RequestBody Tx<CashService.Match> tx) {
        return write(tx,"match",()->cash.match(tx.data,actor()));
    }
    @GetMapping("/invoices") @SaCheckPermission("erp:accounting:invoice")
    public ServerResponseEntity<?> invoices() {return success(cash.invoices());}
    @PostMapping("/invoices") @SaCheckPermission("erp:accounting:bill")
    public ServerResponseEntity<?> invoice(@RequestBody Tx<CashService.Bill> tx) {return write(tx,"bill",()->cash.bill(tx.data,actor()));}

    @GetMapping("/vouchers") @SaCheckPermission("erp:accounting:voucher")
    public ServerResponseEntity<?> vouchers(@RequestParam String period) {return success(statements.vouchers(period));}
    @PostMapping("/vouchers") @SaCheckPermission("erp:accounting:prepare")
    public ServerResponseEntity<?> manual(@RequestBody Tx<Manual> tx) {return write(tx,"draft",()->books.manual(tx.id,tx.data,actor()));}
    @PostMapping("/vouchers/action") @SaCheckPermission("erp:accounting:voucher")
    public ServerResponseEntity<?> review(@RequestBody Tx<Action> tx) {
        String action=required(tx.data==null?null:tx.data.action(),16);
        StpUtil.checkPermission("erp:accounting:"+(Set.of("REVERSE","POST").contains(action)?"post":"review"));
        return write(tx,"voucher",()->books.change(tx.data,actor()));
    }
    @GetMapping("/lines")
    @SaCheckPermission(value={"erp:accounting:voucher","erp:accounting:ledger","erp:accounting:statements"},mode=SaMode.OR)
    public ServerResponseEntity<?> lines(@RequestParam String period,@RequestParam(required=false) Long voucherId,
                                         @RequestParam(required=false) String account) {
        if(voucherId!=null) StpUtil.checkPermission("erp:accounting:voucher");
        return success(statements.lines(period,voucherId,account));
    }
    @GetMapping("/budgets") @SaCheckPermission("erp:accounting:budget")
    public ServerResponseEntity<?> budgets() {return success(budgets.list());}
    @PostMapping("/budgets") @SaCheckPermission("erp:accounting:control")
    public ServerResponseEntity<?> create(@RequestBody Tx<BudgetService.Budget> tx) {return write(tx,"budget",()->budgets.create(tx.data,actor()));}
    @PostMapping("/budgets/action") @SaCheckPermission("erp:accounting:control")
    public ServerResponseEntity<?> budgetChange(@RequestBody Tx<BudgetService.Change> tx) {return write(tx,"change",()->budgets.change(tx.data,actor()));}
    @GetMapping("/fixed-assets") @SaCheckPermission("erp:accounting:asset")
    public ServerResponseEntity<?> assets() {return success(assets.list());}
    @PostMapping("/fixed-assets") @SaCheckPermission("erp:accounting:maintain")
    public ServerResponseEntity<?> purchase(@RequestBody Tx<AssetLedger.Asset> tx) {return write(tx,"asset",()->assets.acquire(tx.data,actor()));}
    @PostMapping("/fixed-assets/action") @SaCheckPermission("erp:accounting:maintain")
    public ServerResponseEntity<?> move(@RequestBody Tx<AssetLedger.Move> tx) {return write(tx,"move",()->assets.move(tx.data,actor()));}
    @PostMapping("/fixed-assets/depreciate") @SaCheckPermission("erp:accounting:maintain")
    public ServerResponseEntity<?> depreciate(@RequestBody Tx<String> tx) {
        return write(tx,"depreciate",()->{
            require(books.current().equals(tx.data),"期间已变化，请刷新");
            assets.depreciation(actor());
        });
    }
    @GetMapping("/statements")
    @SaCheckPermission(value={"erp:accounting:statements","erp:accounting:ledger"},mode=SaMode.OR)
    public ServerResponseEntity<?> statements(@RequestParam String period) {return success(statements.report(period));}
    @GetMapping("/periods/checks") @SaCheckPermission("erp:accounting:period")
    public ServerResponseEntity<?> checks() {return success(statements.checks(books.current()));}
    @PostMapping("/periods/close") @SaCheckPermission("erp:accounting:close")
    public ServerResponseEntity<?> close(@RequestBody Tx<String> tx) {return write(tx,"close",()->statements.close(tx.data,actor()));}
}
