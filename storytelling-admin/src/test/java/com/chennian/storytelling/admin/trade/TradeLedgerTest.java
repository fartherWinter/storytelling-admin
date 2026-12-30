package com.chennian.storytelling.admin.trade;

import com.chennian.storytelling.common.exception.ServiceException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TradeLedgerTest {
    private BigDecimal value(String amount) { return new BigDecimal(amount); }

    @Test
    void aPartialReturnOffsetsUnpaidPrincipalBeforeAllowingACashRefund() {
        // Four pieces at 10.25; only 25 actually changed hands.
        var paid=TradeLedger.settle(value("41.00"),value("0.00"),value("25.00"),false);
        var afterOneReturn=value("30.75");
        assertThrows(ServiceException.class,()->TradeLedger.settle(afterOneReturn,paid,value("1.00"),true));
        var afterTwoReturns=value("20.50");
        assertThrows(ServiceException.class,()->TradeLedger.settle(afterTwoReturns,paid,value("4.51"),true));
        assertThrows(ServiceException.class,()->TradeLedger.settle(afterTwoReturns,paid,value("4.50"),false));
        var net=TradeLedger.settle(afterTwoReturns,paid,value("4.50"),true);
        assertEquals(afterTwoReturns,net);
        assertThrows(ServiceException.class,()->TradeLedger.settle(afterTwoReturns,net,value("0.01"),true));
    }

    @Test
    void rejectsFractionalCentsAndOverpaymentAfterPartialSettlement() {
        var posted=value("78.75");
        var paid=TradeLedger.settle(posted,value("0.00"),value("30.00"),false);
        for (String invalid:new String[]{"0","-1","0.001","48.76"})
            assertThrows(ServiceException.class,()->TradeLedger.settle(posted,paid,value(invalid),false));
        assertEquals(posted,TradeLedger.settle(posted,paid,value("48.75"),false));
    }
}
