package com.chennian.storytelling.admin.operations;

import com.chennian.storytelling.common.exception.ServiceException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static com.chennian.storytelling.admin.operations.MaterialPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class FactoryTest {
    private static Recipe recipe(Part... parts) { return new Recipe("revision-a",List.of(parts)); }
    @Test void virtualAssemblyConsumesLeavesButMakeGeneratesOneChildRequirement() {
        var s=recipe(new Part(1,2,"BUY"));
        var f=recipe(new Part(3,1,"EXPLODE"),new Part(2,1,"BUY"));
        var requirements=new MaterialPlan(Map.of(3L,s,4L,f)).explode(4,10);
        assertEquals(Map.of(1L,new Requirement(20,null),2L,new Requirement(10,null)),requirements);
        var separate=recipe(new Part(3,1,"MAKE"),new Part(2,1,"BUY"));
        var children=new MaterialPlan(Map.of(3L,s,4L,separate)).explode(4,10);
        assertEquals(Map.of(3L,new Requirement(10,s.id()),2L,new Requirement(10,null)),children);
    }
    @Test void rejectsIndirectCycleAndOverflowBeforeSavingAnyPlan() {
        var cyclic=new MaterialPlan(Map.of(1L,recipe(new Part(2,1,"MAKE")),2L,recipe(new Part(1,1,"EXPLODE"))));
        assertThrows(ServiceException.class,()->cyclic.explode(1,1));
        var huge=new MaterialPlan(Map.of(1L,recipe(new Part(2,Integer.MAX_VALUE,"BUY"))));
        assertThrows(ServiceException.class,()->huge.explode(1,2));
    }
    @Test void laborAndCumulativeCostUseCentsEvenAcrossOddPartialReleases() {
        var start=LocalDateTime.of(2026,12,30,8,0);
        assertEquals(new BigDecimal("60.00"),DeliveryController.labor(new BigDecimal("30"),start,start.plusHours(2)));
        assertThrows(ServiceException.class,()->DeliveryController.labor(BigDecimal.TEN,start,start.minusMinutes(1)));
        assertEquals(new BigDecimal("6.67"),InspectionController.cumulative(BigDecimal.TEN,2,3));
        assertEquals(new BigDecimal("10.00"),InspectionController.cumulative(BigDecimal.TEN,3,3));
    }
    @Test void settlementClearsEmployeeLoanAndOnlyPostsTheNetCashDifference() {
        var loan=new BigDecimal("500.00");
        for (String paid:List.of("0.00","420.00","500.00","550.00")) {
            var amount=new BigDecimal(paid);
            var entries=DeliveryController.reimbursement(amount,loan,"employee","department","project");
            var borrowed=entries.stream().filter(e->e.account().equals("1221")).findFirst().orElseThrow();
            assertEquals("employee",borrowed.auxiliary());
            assertEquals(loan,borrowed.credit());
            var bank=entries.stream().filter(e->e.account().equals("1002")).toList();
            switch(paid) {
                case "0.00" -> assertEquals(loan,bank.getFirst().debit());
                case "420.00" -> assertEquals(new BigDecimal("80.00"),bank.getFirst().debit());
                case "500.00" -> assertTrue(bank.isEmpty());
                case "550.00" -> assertEquals(new BigDecimal("50.00"),bank.getFirst().credit());
            }
            var net=entries.stream().map(e->e.debit().subtract(e.credit())).reduce(BigDecimal.ZERO,BigDecimal::add);
            assertEquals(0,net.signum());
        }
    }
}
