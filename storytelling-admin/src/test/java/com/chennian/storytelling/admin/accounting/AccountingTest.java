package com.chennian.storytelling.admin.accounting;

import com.chennian.storytelling.common.exception.ServiceException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import static java.math.BigDecimal.ZERO;
import static org.junit.jupiter.api.Assertions.*;
import static com.chennian.storytelling.admin.accounting.BookService.*;

class AccountingTest {
    private BigDecimal n(long value) {return BigDecimal.valueOf(value);}
    private void equalsAmount(long expected,BigDecimal actual) {
        assertEquals(0,n(expected).compareTo(actual),()->"expected "+expected+", got "+actual);
    }
    @Test void allThreeStatementsTieAndClosingDoesNotDoubleCountProfit() {
        var open=List.of(
                row("1002","CASH",1000,70,60,10),row("4001","EQUITY",-1000,0,0,0),
                row("1405","ASSET",0,100,60,40),row("2202","LIABILITY",0,60,100,-40),
                row("1122","ASSET",0,90,70,20),row("6001","INCOME",0,0,90,-90),
                row("6401","EXPENSE",0,60,0,60));
        var closed=List.of(open.get(0),open.get(1),open.get(2),open.get(3),open.get(4),
                row("6001","INCOME",0,90,90,-90),row("6401","EXPENSE",0,60,60,60),
                row("4104","EQUITY",0,0,30,-30));
        for(var trial:List.of(open,closed)) {
            var t=Statements.totals(trial);
            equalsAmount(1070,t.get("assets"));
            equalsAmount(40,t.get("liabilities"));
            equalsAmount(1030,t.get("equity"));
            equalsAmount(30,t.get("profit"));
            equalsAmount(30,t.get("gross"));
            equalsAmount(10,t.get("cash").subtract(t.get("openingCash")));
            assertEquals(t.get("debit"),t.get("credit"));
        }
    }
    private Map<String,Object> row(String code,String category,int opening,int debit,int credit,int activity) {
        return Map.of("code",code,"category",category,"opening",opening,"debit",debit,"credit",credit,
                "balance",opening+debit-credit,"activity",activity);
    }
    @Test void aPaymentCannotBeAllocatedTwiceToOneOrderOrExceedTheCashBalance() {
        var a=new CashService.Split("first",n(600));
        var b=new CashService.Split("second",n(400));
        equalsAmount(200,CashService.remainder(n(1200),List.of(a,b)));
        assertThrows(ServiceException.class,()->CashService.remainder(n(1200),List.of(a,a)));
        assertThrows(ServiceException.class,()->CashService.remainder(n(999),List.of(a,b)));
        assertEquals(new BigDecimal("13.00"),CashService.tax(n(113),n(13)));
    }
    @Test void movingAverageAndPartialReturnsLeaveNoFractionalCentOnLastUnit() {
        var cost=new BigDecimal("10.00");
        var first=TradePosting.slice(cost,3,1);
        var next=TradePosting.slice(cost.subtract(first),2,1);
        var last=TradePosting.slice(cost.subtract(first).subtract(next),1,1);
        assertEquals(new BigDecimal("3.33"),first);
        assertEquals(new BigDecimal("3.34"),next);
        assertEquals(cost,first.add(next).add(last));
        assertThrows(ServiceException.class,()->TradePosting.slice(cost,3,4));
    }
    @Test void budgetExecutionReplacesReservationBeforeRemainderIsReleased() {
        equalsAmount(400,BudgetService.left(n(1000),n(600),ZERO));
        equalsAmount(400,BudgetService.left(n(1000),n(200),n(400)));
        equalsAmount(600,BudgetService.left(n(1000),ZERO,n(400)));
        assertThrows(ServiceException.class,()->BudgetService.left(n(1000),n(601),n(400)));
    }
    @Test void depreciationStartsNextMonthIsRepeatableAndStopsAtResidual() {
        equalsAmount(0,AssetLedger.due(n(1200),ZERO,ZERO,12,0));
        equalsAmount(100,AssetLedger.due(n(1200),ZERO,ZERO,12,1));
        equalsAmount(0,AssetLedger.due(n(1200),ZERO,n(100),12,1));
        equalsAmount(0,AssetLedger.due(n(1200),n(12),n(1188),12,13));
        var accrued=ZERO;
        for(int m=1;m<=36;m++)accrued=accrued.add(AssetLedger.due(n(1000),n(1),accrued,36,m));
        equalsAmount(999,accrued);
    }
    @Test void voucherRequiresBalancedSingleSidedCentAmounts() {
        var debit=line("1001",n(15));
        balance(List.of(debit,debit.opposite()));
        assertThrows(ServiceException.class,()->balance(List.of(debit,line("1002",n(-14)))));
        assertThrows(ServiceException.class,()->balance(List.of(debit,new Line("1002",n(1),n(16),"","","",""))));
        var fractional=line("1001",new BigDecimal("0.001"));
        assertThrows(ServiceException.class,()->balance(List.of(fractional,fractional.opposite())));
    }
}
