package com.chennian.storytelling.admin.accounting;

import com.chennian.storytelling.admin.trade.TradeLedger;
import com.chennian.storytelling.admin.trade.TradeOrders;
import com.chennian.storytelling.common.exception.ServiceException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static com.chennian.storytelling.admin.accounting.BookService.*;
import static java.math.BigDecimal.ZERO;
import static org.junit.jupiter.api.Assertions.*;

/** Standalone with scripts/acceptance/Accounting.ps1. All data lives in a new throwaway database. */
public class AccountingScenario {
    private final JdbcTemplate db;
    private final BookService book;
    private final Statements statements;
    private final TradePosting posting;
    private final CashService cash;
    private final BudgetService budgets;
    private final AssetLedger assets;
    private final TradeLedger trade;
    private AccountingScenario(JdbcTemplate db) {
        this.db=db;
        book=new BookService(db);
        assets=new AssetLedger(db,book);
        statements=new Statements(db,book,assets);
        posting=new TradePosting(db,book);
        budgets=new BudgetService(db);
        var orders=new TradeOrders(db,new ObjectMapper());
        trade=new TradeLedger(db,orders,null,null);
        cash=new CashService(db,book,trade,orders);
    }
    public static void main(String[] args) throws Exception {
        if(!args[0].matches("[0-9]{1,5}") || !args[1].matches("fin_[a-f0-9]{20}"))throw new IllegalArgumentException("Not a finance sandbox");
        String password=new BufferedReader(new InputStreamReader(System.in)).readLine();
        var ds=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:"+args[0]+"/"+args[1]+
                "?sslMode=DISABLED&allowPublicKeyRetrieval=true&characterEncoding=UTF-8",args[1],password);
        var db=new JdbcTemplate(ds);
        assertEquals(args[1],db.queryForObject("SELECT DATABASE()",String.class));
        try(var connection=ds.getConnection()) {
            for(int i=2;i<args.length;i++)
                ScriptUtils.executeSqlScript(connection,new EncodedResource(new FileSystemResource(args[i]),StandardCharsets.UTF_8));
        }
        var transactions=new TransactionTemplate(new DataSourceTransactionManager(ds));
        transactions.executeWithoutResult(tx->{
            new AccountingScenario(db).reconciliation(tx);
            tx.setRollbackOnly();
        });
        transactions.executeWithoutResult(tx->{
            new AccountingScenario(db).run();
            tx.setRollbackOnly();
        });
        System.out.println("PASS: isolated MySQL accounting scenario rolled back");
    }
    private int count(String sql,Object... args) {return db.queryForObject(sql,Integer.class,args);}
    private static BigDecimal n(int amount) {return BigDecimal.valueOf(amount);}
    private void equal(int expected,Object actual) {assertEquals(0,n(expected).compareTo(decimal(actual)),()->"expected "+expected+", got "+actual);}
    private void order(String id,String kind,int total) {
        db.update("""
                INSERT INTO erp_trade_order(id,order_no,kind,state,revision,owner_id,partner_id,partner_name,
                delivery_on,due_on,reason,total,posted) VALUES(?,?,?,'COMPLETED',1,1,1,'Partner',CURRENT_DATE,CURRENT_DATE,'test',?,?)
                """,id,id,kind,total,total);
    }
    private void movement(String id,int before,int delta,int unitPrice) {
        db.update("INSERT INTO erp_inventory_operation(business_no,request_body,operator_id) VALUES(?,'{}',1)",id);
        db.update("""
                INSERT INTO erp_inventory_log(product_id,product_name,product_code,warehouse_id,warehouse_name,operation_type,
                before_quantity,after_quantity,change_quantity,document_number,operator_id,operator_name)
                VALUES(1,'Product','SKU',1,'A',?,?,?,?,?,1,'test')
                """,delta>0?1:delta<0?2:5,before,before+delta,delta,id);
        if(delta==0) return;
        int qty=Math.abs(delta);
        order(id,delta>0?"PURCHASE":"SALE",qty*unitPrice);
        db.update("""
                INSERT INTO erp_trade_line(order_id,revision,product_id,warehouse_id,product_code,product_name,warehouse_name,price,quantity,fulfilled)
                VALUES(?,1,1,1,'SKU','Product','A',?,?,?)
                """,id,unitPrice,qty,qty);
        db.update("INSERT INTO erp_trade_entry(id,order_id,event_type,amount,actor_id,actor_name,note,payload) VALUES(?,?,'FULFILL',?,1,'test','scenario','{}')",id,id,qty*unitPrice);
        db.update("INSERT INTO erp_trade_movement(business_no,entry_id,line_id,quantity) SELECT ?,?,id,? FROM erp_trade_line WHERE order_id=?",id,id,qty,id);
    }
    private void material(String type,String ref,int product,int before,int delta) {
        String number="OP:"+type+":JOB:"+ref;
        db.update("INSERT INTO erp_inventory_operation(business_no,request_body,operator_id) VALUES(?,'{}',1)",number);
        db.update("""
                INSERT INTO erp_inventory_log(product_id,product_name,product_code,warehouse_id,warehouse_name,operation_type,
                before_quantity,after_quantity,change_quantity,document_number,operator_id,operator_name)
                VALUES(?,'Product','SKU',1,'A',?,?,?,?,?,1,'test')
                """,product,delta>0?1:2,before,before+delta,delta,number);
        db.update("INSERT INTO erp_ops_stock(business_no,job_id,action,product_id,qty,amount,lot) VALUES(?,'JOB',?,?,?,999,'LOT')",
                number,type,product,Math.abs(delta));
    }
    private void receipt(String order,String doc,int before,int change,String original) {
        db.update("INSERT INTO erp_inventory_operation(business_no,request_body,operator_id) VALUES(?,'{}',1)",doc);
        db.update("""
            INSERT INTO erp_inventory_log(product_id,product_name,product_code,warehouse_id,warehouse_name,operation_type,
            before_quantity,after_quantity,change_quantity,document_number,operator_id,operator_name)
            VALUES(1,'Product','SKU',1,'A',?,?,?,?,?,1,'test')
            """,change>0?1:2,before,before+change,change,doc);
        db.update("""
            INSERT INTO erp_trade_entry(id,order_id,event_type,amount,actor_id,actor_name,note,payload)
            SELECT ?,order_id,?,price*?,1,'test','scenario','{}' FROM erp_trade_line WHERE order_id=?
            """,doc,original==null?"FULFILL":"RETURN",Math.abs(change),order);
        db.update("""
            INSERT INTO erp_trade_movement(business_no,entry_id,line_id,quantity,original_no)
            SELECT ?,?,id,?,? FROM erp_trade_line WHERE order_id=?
            """,doc,doc,Math.abs(change),original,order);
        db.update("UPDATE erp_trade_order SET posted=posted+(SELECT amount FROM erp_trade_entry WHERE id=?)*? WHERE id=?",doc,original==null?1:-1,order);
    }
    private void reconciliation(org.springframework.transaction.TransactionStatus tx) {
        db.update("INSERT INTO erp_product(product_id,product_code,product_name) VALUES(1,'SKU','Product')");
        order("BUY","PURCHASE",41);
        order("SELL","SALE",30);
        db.update("UPDATE erp_trade_order SET posted=0 WHERE id IN ('BUY','SELL')");
        db.update("""
            INSERT INTO erp_trade_line(order_id,revision,product_id,warehouse_id,product_code,product_name,warehouse_name,price,quantity,fulfilled,returned)
            VALUES('BUY',1,1,1,'SKU','Product','A',10.25,4,4,2),('SELL',1,1,1,'SKU','Product','A',15,2,2,1)
            """);
        var query=new Reconciliation(db);
        assertEquals("未开账",query.trace("BUY").state());
        assertNull(query.cashBalance());
        String p="2026-01";
        var opening=new BigDecimal("120.50");
        book.open(new Opening("Test",p,ZERO,opening,opening,List.of(),List.of()),1);
        assertEquals(opening,query.cashBalance());
        receipt("BUY","IN",0,4,null);
        trade.pay("BUY",new TradeLedger.Payment(UUID.randomUUID(),n(25),false,"pay"),2,"finance");
        receipt("BUY","OUT",4,-2,"IN");
        assertEquals(new BigDecimal("-4.50"),query.trace("BUY").balance());
        trade.pay("BUY",new TradeLedger.Payment(UUID.randomUUID(),new BigDecimal("4.50"),true,"refund"),2,"finance");
        assertEquals("待同步",query.trace("BUY").state());
        assertNull(query.trace("BUY").difference());
        assertEquals(4,query.pending().size());
        assertThrows(ServiceException.class,()->statements.close(p,3));
        var savepoint=tx.createSavepoint();
        db.update("UPDATE erp_inventory_log SET before_quantity=5,after_quantity=3 WHERE document_number='OUT'");
        assertThrows(ServiceException.class,()->posting.sync(Map.of(),2));
        tx.rollbackToSavepoint(savepoint);
        assertEquals(0,count("SELECT COUNT(*) FROM erp_fin_cost"));
        posting.sync(Map.of(),2);
        equal(2,db.queryForObject("SELECT quantity FROM erp_fin_stock WHERE product_id=1",Integer.class));
        assertEquals(new BigDecimal("20.50"),query.trace("BUY").fulfilled());
        assertEquals(new BigDecimal("20.50"),query.trace("BUY").settled());
        db.update("UPDATE erp_trade_order SET posted=20.51 WHERE id='BUY'");
        var offByCent=query.trace("BUY");
        assertEquals("确有差异",offByCent.state());
        assertEquals(new BigDecimal("0.01"),offByCent.fulfillmentDifference());
        equal(0,offByCent.settlementDifference());
        equal(0,offByCent.difference());
        db.update("UPDATE erp_trade_order SET posted=20.50 WHERE id='BUY'");
        var costs=(List<?>)posting.overview(p,true).get("costs");
        assertEquals(2,costs.size());
        assertTrue(costs.stream().allMatch(row->"BUY".equals(((Map<?,?>)row).get("orderId"))));
        var limited=(List<?>)posting.overview(p,false).get("costs");
        assertTrue(limited.stream().allMatch(row->((Map<?,?>)row).get("orderId")==null));
        var start=LocalDateTime.of(2026,1,15,23,59);
        var end=start.plusDays(1);
        db.update("UPDATE erp_fin_voucher SET posted_at=? WHERE source LIKE 'T:%'",start);
        var cashReview=query.cashReview(opening,new BigDecimal("120.10"),start,end);
        assertEquals(new BigDecimal("100.00"),cashReview.actual());
        assertEquals(new BigDecimal("-20.10"),cashReview.difference());
        receipt("SELL","S1",2,-1,null);
        receipt("SELL","S2",1,-1,null);
        trade.pay("SELL",new TradeLedger.Payment(UUID.randomUUID(),n(30),false,"sale"),2,"finance");
        receipt("SELL","R",0,1,"S1");
        trade.pay("SELL",new TradeLedger.Payment(UUID.randomUUID(),n(15),true,"refund"),2,"finance");
        posting.sync(Map.of(),2);
        db.update("UPDATE erp_fin_voucher SET posted_at=? WHERE source LIKE 'T:%' AND posted_at<>?",end,start);
        assertEquals(cashReview,query.cashReview(opening,new BigDecimal("120.10"),start,end));
        equal(115,query.cashReview(opening,ZERO,start,end.plusSeconds(1)).actual());
        System.out.println("PASS P50: posted cash 100.00 minus 120.10, exclusive end and replay");
        var vouchers=statements.vouchers(p);
        posting.sync(Map.of(),2);
        assertEquals(vouchers,statements.vouchers(p));
        assertTrue(query.pending().isEmpty());
        for(String key:List.of("BUY","SELL")){
            var result=query.trace(key);
            assertEquals("已入账",result.state());
            equal(0,result.difference());equal(0,result.balance());
            assertTrue(result.rows().stream().allMatch(row->row.voucher()!=null&&row.debit().compareTo(row.credit())==0));
        }
        assertEquals(new BigDecimal("10.25"),db.queryForObject("SELECT SUM(cost) FROM erp_fin_cost WHERE revenue IS NOT NULL",BigDecimal.class));
        equal(1,db.queryForObject("SELECT quantity FROM erp_fin_stock WHERE product_id=1",Integer.class));
        equal(15,query.trace("SELL").fulfilled());
        db.update("UPDATE erp_fin_line SET debit=14 WHERE account='1122' AND debit=15");
        assertEquals("确有差异",query.trace("SELL").state());
        db.update("UPDATE erp_fin_line SET debit=15 WHERE account='1122' AND debit=14");
        statements.close(p,3);
        System.out.println("PASS P44: purchase 20.50, split sale 15, refunds, rollback, journal variance and close");
    }
    private void production() {
        db.update("INSERT INTO erp_product(product_id,product_code,product_name) VALUES(2,'FINISHED','Finished Product')");
        db.update("INSERT INTO erp_ops_employee(id,code,name,dept_id,title,skills,rate,hired) VALUES('EMP','EMP','Worker',100,'Operator','Test',60,CURRENT_DATE)");
        db.update("INSERT INTO erp_ops_bom(id,product_id,revision,active) VALUES('BOM',2,1,1)");
        db.update("INSERT INTO erp_ops_job(id,bom_id,warehouse_id,qty,due,state) VALUES('JOB','BOM',1,10,CURRENT_DATE,'RUNNING')");
        db.update("INSERT INTO erp_ops_charge(id,employee_id,job_id,kind,amount,note,state,owner_id) VALUES('TIME','EMP','JOB','TIME',60,'work','APPROVED',1)");
        movement("PO2",4,20,10);
        material("I","issue",1,24,-20);
        material("R","return",1,4,2);
        material("F","batch1",2,0,4);
        posting.sync(Map.of(),2);
        equal(20,db.queryForObject("SELECT cost FROM erp_fin_cost WHERE business_no='OP:R:JOB:return'",BigDecimal.class));
        equal(96,db.queryForObject("SELECT valuation FROM erp_fin_stock WHERE product_id=2",BigDecimal.class));
        material("F","batch2",2,4,5);
        db.update("UPDATE erp_ops_job SET state='DONE',passed=9,scrapped=1 WHERE id='JOB'");
        posting.sync(Map.of(),2);
        posting.sync(Map.of(),2);
        equal(216,db.queryForObject("SELECT valuation FROM erp_fin_stock WHERE product_id=2",BigDecimal.class));
        equal(0,db.queryForObject("SELECT SUM(debit-credit) FROM erp_fin_line WHERE account='5001'",BigDecimal.class));
        equal(60,db.queryForObject("SELECT SUM(credit) FROM erp_fin_line WHERE account='2211'",BigDecimal.class));
        equal(24,db.queryForObject("SELECT debit FROM erp_fin_line l JOIN erp_fin_voucher v ON l.voucher_id=v.id WHERE v.source='WIP:JOB' AND l.account='6401'",BigDecimal.class));
        System.out.println("PASS: actual lot return 20, net issued 180 + labor 60 = good output 216 + scrap 24, WIP zero");
    }
    private void run() {
        assertEquals(2,count("""
                SELECT COUNT(*) FROM sys_role_menu m JOIN sys_role r ON r.role_id=m.role_id
                WHERE m.menu_id=7230 AND r.role_key IN ('admin','finance_lead')
                """));
        assertEquals(0,count("""
                SELECT COUNT(*) FROM sys_role_menu m JOIN sys_role r ON r.role_id=m.role_id
                WHERE m.menu_id BETWEEN 7221 AND 7230 AND r.role_key='manager'
                """));
        db.update("INSERT INTO erp_product(product_id,product_code,product_name) VALUES(1,'SKU','Product')");
        db.update("INSERT INTO erp_customer(customer_id,customer_code,customer_name) VALUES(1,'C','Customer')");
        String p="2025-01";
        book.open(new Opening("Demo",p,ZERO,n(1000),n(1000),List.of(),List.of()),1);
        assertEquals(p,book.current());
        movement("PO",0,10,10);
        movement("RESERVE",10,0,0);
        movement("RELEASE",10,0,0);
        movement("SO",10,-6,15);
        trade.pay("PO",new TradeLedger.Payment(UUID.randomUUID(),n(60),false,"test"),2,"finance");
        trade.pay("SO",new TradeLedger.Payment(UUID.randomUUID(),n(70),false,"test"),2,"finance");
        posting.sync(Map.of(),2);
        posting.sync(Map.of(),2);
        assertEquals(2,count("SELECT COUNT(*) FROM erp_fin_cost"));
        assertEquals(5,count("SELECT COUNT(*) FROM erp_fin_voucher"));
        var totals=(Map<?,?>)statements.report(p).get("totals");
        equal(1010,totals.get("cash"));equal(1070,totals.get("assets"));equal(1030,totals.get("equity"));
        equal(30,totals.get("profit"));equal(10,totals.get("cashChange"));
        assertFalse(statements.lines(p,null,"1405").isEmpty());
        assertEquals(5,statements.vouchers(p).size());
        assertFalse(posting.overview(p,false).isEmpty());
        System.out.println("PASS: roles, opening, quantity-neutral reservations, costing, duplicate sync, 1070 = 40 + 1030, profit 30, cash +10");
        long lineId=db.queryForObject("SELECT id FROM erp_fin_line WHERE account='1002' AND debit=70",Long.class);
        cash.importBank(List.of(new CashService.BankRow("R1","1002",LocalDate.of(2025,1,15),n(70),"test")));
        cash.match(new CashService.Match("R1",lineId),2);
        assertThrows(ServiceException.class,()->cash.match(new CashService.Match("R1",lineId),2));
        assertFalse(cash.bank().isEmpty());
        statements.close(p,3);
        equal(30,((Map<?,?>)statements.report(p).get("totals")).get("profit"));
        assertThrows(ServiceException.class,()->statements.close(p,3));
        order("A","SALE",600);
        order("B","SALE",400);
        var payment=new CashService.Payment("SALE","1002",null,1,n(1200),"received",
                List.of(new CashService.Split("A",n(600)),new CashService.Split("B",n(400))));
        var cashId=UUID.randomUUID();
        db.update("INSERT INTO erp_fin_request(id,actor,operation,payload) VALUES(?,2,'payment','{}')",cashId.toString());
        cash.pay(cashId,payment,2,"cashier");
        var split=new Reconciliation(db).trace("A").rows().getFirst();
        assertNotNull(split.cashVoucher());
        assertNotNull(split.voucher());
        assertEquals("已入账",split.state());
        equal(0,split.difference());
        equal(200,db.queryForObject("SELECT unapplied FROM erp_fin_cash",BigDecimal.class));
        assertEquals(2,count("SELECT COUNT(*) FROM erp_fin_allocation"));
        cash.bill(new CashService.Bill("INV-A","A",null,n(113),n(13)),2);
        cash.bill(new CashService.Bill("RED",null,"INV-A",n(113),null),2);
        equal(0,db.queryForObject("SELECT SUM(tax) FROM erp_fin_invoice",BigDecimal.class));
        assertFalse(cash.cash().isEmpty());assertFalse(cash.invoices().isEmpty());
        System.out.println("PASS: bank matching, closed period, 1200 - 600 - 400 = 200, invoice reversal");
        book.manual(UUID.randomUUID(),new Manual("manual",List.of(line("6602",n(1)),line("1002",n(-1),"","OPERATING"))),2);
        long vid=db.queryForObject("SELECT id FROM erp_fin_voucher WHERE status='DRAFT'",Long.class);
        assertThrows(ServiceException.class,()->book.change(new Action(vid,"APPROVE",null),2));
        book.change(new Action(vid,"APPROVE",null),3);
        book.change(new Action(vid,"POST",null),2);
        budgets.create(new BudgetService.Budget("2025","Sales","P","6602",n(1000)),2);
        budgets.reserve("REQ",1,n(600),2);
        assertThrows(ServiceException.class,()->budgets.reserve("REQ-2",1,n(401),2));
        budgets.execute("REQ",n(400),2);
        budgets.release("REQ",2);
        equal(600,db.queryForObject("SELECT quota-reserved-spent FROM erp_fin_budget",BigDecimal.class));
        assets.acquire(new AssetLedger.Asset("FA","Printer","Sales","Keeper",LocalDate.of(2025,2,1),n(1200),ZERO,12),2);
        assets.depreciation(2);
        statements.close("2025-02",3);
        assets.depreciation(2);
        assets.depreciation(2);
        equal(100,db.queryForObject("SELECT accumulated FROM erp_fin_asset",BigDecimal.class));
        assertEquals(1,count("SELECT COUNT(*) FROM erp_fin_asset_log WHERE action='DEPRECIATE'"));
        assertEquals(1,count("SELECT COUNT(*) FROM erp_fin_voucher WHERE source LIKE 'DEP:%'"));
        System.out.println("PASS: maker/checker separation, budget ceiling and release, depreciation exactly once");
        production();
    }
}
