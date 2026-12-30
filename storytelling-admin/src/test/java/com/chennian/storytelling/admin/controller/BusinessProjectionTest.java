package com.chennian.storytelling.admin.controller;

import com.chennian.storytelling.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static com.chennian.storytelling.admin.controller.BusinessProjection.*;
import static java.math.BigDecimal.*;
import static org.junit.jupiter.api.Assertions.*;

class BusinessProjectionTest {
    @Test void segregatesWarehousesAndNeverConsumesHeldUnitsTwice(){
        var snapshot=new Snapshot("2026-12-01",null,Map.of("1:A",4L,"1:B",100L),List.of(),List.of(
                new Item("1:A","SO1","SALE",0,0,8,6,valueOf(15),TEN)));
        var result=run(snapshot,7,Shock.BASE);
        assertEquals(0,result.shortage());assertEquals(0,result.margin().compareTo(valueOf(40)));
        assertNull(result.minimum());assertNull(result.gap());
        var stress=run(snapshot,7,new Shock(100,0,0,0,0));
        assertEquals(6,stress.shortage());assertEquals(List.of("SO1"),stress.risks());
        assertEquals(result,run(snapshot,7,Shock.BASE));
    }
    @Test void supplyDelayBlocksProductionAndCashFollowsActualDelivery(){
        var snapshot=new Snapshot("2026-12-01",TEN,Map.of(),List.of(new Flow(0,valueOf(-12))),List.of(
                new Item("A","PO","PURCHASE",0,0,5,0,TEN,ZERO),
                new Item("A","JOB","NEED",0,0,5,0,ZERO,ZERO),
                new Item("F","JOB","MAKE",0,0,2,0,ZERO,ZERO),
                new Item("F","SO","SALE",1,3,2,0,valueOf(40),valueOf(25))));
        var base=run(snapshot,30,Shock.BASE);
        assertEquals(0,base.gap().compareTo(valueOf(52)));
        assertEquals(0,base.days().get(3).cash().compareTo(valueOf(28)));
        var stress=run(snapshot,90,new Shock(0,0,1,0,0));
        assertEquals(2,stress.delayed());assertEquals(0,stress.revenue().signum());
        assertEquals(1,run(snapshot,7,new Shock(0,0,0,50,7)).shortage());
        assertThrows(ServiceException.class,()->run(snapshot,8,Shock.BASE));
    }
}
