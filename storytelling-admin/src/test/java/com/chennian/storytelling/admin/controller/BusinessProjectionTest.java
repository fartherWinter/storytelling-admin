package com.chennian.storytelling.admin.controller;

import com.chennian.storytelling.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static com.chennian.storytelling.admin.controller.BusinessProjection.*;
import static java.math.BigDecimal.*;
import static org.junit.jupiter.api.Assertions.*;

class BusinessProjectionTest {
    @Test void reviewWindowUsesSnapshotTimeAndStopsAtTheExclusiveEnd(){
        var start=java.time.LocalDateTime.parse("2026-12-31T14:00:00");
        var tomorrow=BusinessExecution.Window.of(start,start.plusHours(12),7);
        assertTrue(tomorrow.partial());
        assertEquals(2,tomorrow.day());
        assertEquals(start,tomorrow.from());
        var ended=BusinessExecution.Window.of(start,start.plusDays(9),7);
        assertFalse(ended.partial());
        assertEquals(7,ended.day());
        assertEquals("2027-01-07T00:00",ended.until().toString());
    }
    @Test void historicalJsonKeepsFrozenOrderEvenForOverdueOrders() throws Exception {
        String old="""
            {"date":"2026-12-01","cash":null,"available":{"1:1":5,"1:2":50},"flows":[],"items":[
             {"key":"1:1","document":"B","kind":"NEED","day":-2,"due":0,"qty":5,"held":0,"price":0,"cost":0},
             {"key":"1:1","document":"A","kind":"NEED","day":-2,"due":0,"qty":5,"held":0,"price":0,"cost":0}]}
            """;
        var frozen=new com.fasterxml.jackson.databind.ObjectMapper().readValue(old,Snapshot.class);
        var result=run(frozen,7,Shock.BASE);
        assertEquals(List.of("A"),result.risks());
        assertEquals(5,result.days().getFirst().shortage());
        assertEquals(result,run(frozen,7,Shock.BASE));
        var line=analyze(frozen,7,Shock.BASE).gaps().getFirst();
        assertNull(line.source());
        assertEquals("2026-12-01",line.date());
        assertEquals("2026-11-29",line.due());
    }
    @Test void gapsKeepTheActualAllocationAndAllDocumentsIncludingNumber101(){
        var items=new ArrayList<Item>();
        items.add(new Item("1:A","PO","PURCHASE",0,0,4,0,TEN,ZERO));
        items.add(new Item("1:A","A","NEED",0,0,8,0,ZERO,ZERO));
        items.add(new Item("2:A","B","NEED",0,0,5,0,ZERO,ZERO));
        for(int n=3;n<=101;n++)items.add(new Item("F:A","XS"+n,"SALE",1,2,2,1,TEN,ZERO));
        var input=new Snapshot("2026-12-31",null,Map.of("1:A",3L,"2:A",2L),List.of(),items);
        var report=analyze(input,7,Shock.BASE);
        var first=report.gaps().getFirst();
        assertEquals(7,first.available());
        assertEquals(7,first.allocated());
        assertEquals(1,first.shortage());
        assertEquals("PO",first.arrivals().getFirst().document());
        assertEquals(3,report.gaps().get(1).shortage());
        assertEquals(report.result().days().getFirst().shortage(),report.gaps().stream().filter(g->g.day()==1).mapToLong(Gap::shortage).sum());
        assertEquals(100,report.result().risks().size());
        assertEquals(101,report.result().delayed());
        var last=report.page(2,100);
        assertEquals(101,last.total());
        assertEquals("XS101",last.rows().getFirst().document());
        assertEquals(1,last.rows().getFirst().held());
        assertEquals("2027-01-01",last.rows().getFirst().date());
        var stressed=analyze(input,7,new Shock(0,0,1,0,0)).gaps().getFirst();
        assertEquals(5,stressed.shortage());
        assertEquals("2027-01-01",stressed.arrivals().getFirst().date());
        assertThrows(ServiceException.class,()->report.page(0,100));
    }
    @Test void onlyReceiptsByDueDateCanCoverRemainingNeed(){
        var input=new Snapshot("2026-12-01",null,Map.of("1:A",3L,"1:B",70L),List.of(),List.of(
                new Item("1:A","PO1","PURCHASE",0,0,2,0,TEN,ZERO),
                new Item("1:A","PO2","PURCHASE",1,1,2,0,TEN,ZERO),
                new Item("1:A","JOB","NEED",1,0,8,0,ZERO,ZERO)));
        assertEquals(1,run(input,7,Shock.BASE).shortage());
        assertEquals(5,run(input,7,new Shock(0,0,2,0,0)).shortage());
    }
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
        var sale=new BusinessProjection.Document("SO","SALE","F");
        assertEquals(0,analyze(snapshot,7,Shock.BASE).expected(sale,1));
        assertEquals(2,analyze(snapshot,7,Shock.BASE).expected(sale,2));
        assertEquals(0,analyze(snapshot,7,new Shock(0,0,1,0,0)).expected(sale,2));
        assertEquals(0,analyze(snapshot,7,new Shock(0,0,1,0,0)).expected(new Document("JOB","MAKE","F"),7));
        assertEquals(1,run(snapshot,7,new Shock(0,0,0,50,7)).shortage());
        assertThrows(ServiceException.class,()->run(snapshot,8,Shock.BASE));
    }
}
