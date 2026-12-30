package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.common.exception.ServiceException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ReplenishmentTest {
    @Test
    void earlierPaymentsAreUnknownBeforeBothMappingAndCollectionAndCutoffIsExcluded() {
        LocalDate cutoff=LocalDate.of(2026,12,30);
        var sales=DemandCatalogue.series(cutoff,cutoff.minusDays(7),Map.of(
                cutoff.minusDays(8),999,cutoff.minusDays(7),3,cutoff.minusDays(1),5,cutoff,999));
        assertEquals(-1,sales[48]);
        assertEquals(3,sales[49]);
        assertEquals(0,sales[50]);
        assertEquals(5,sales[55]);
        assertTrue(DemandStudy.evaluate(cutoff,sales).isEmpty());
    }

    @Test
    void delayAndGrowthAreIndependentAndDoNotMutateTheApprovedQuantities() {
        var days=new ArrayList<>(Collections.nCopies(7,new Forecast.Day(0,0,0,0)));
        days.set(1,new Forecast.Day(4,10,0,0));
        days.set(2,new Forecast.Day(0,0,0,30));
        days.set(4,new Forecast.Day(0,0,45,0));
        days.set(6,new Forecast.Day(0,9,0,0));
        var spec=new Forecast.Assumptions(1,2,days);
        var balances=Map.of(1L,new Stock(80,5));
        var delay=Forecast.run(balances,Replenishment.stress(spec,true),20);
        var growth=Forecast.run(balances,Replenishment.stress(spec,false),20);
        var baseline=Forecast.run(balances,spec,20);
        assertEquals(10,delay.shortage());
        assertEquals(10,delay.points().getLast().target(),"the last shipment leaves the week");
        assertEquals(6,growth.shortage());
        assertEquals(0,baseline.shortage());
        assertEquals(9,baseline.points().getLast().target());
        assertEquals(19,delay.points().getLast().source());
        assertEquals(19,growth.points().getLast().source());
    }

    @Test
    void growthRoundsEachDayUpAndCannotWrapAroundToANegativeDemand() {
        var day=new Forecast.Day(10,20,40,1);
        var spec=new Forecast.Assumptions(1,2,Collections.nCopies(7,day));
        assertEquals(new Forecast.Day(10,20,40,2),Replenishment.stress(spec,false).days().getFirst());
        var max=new Forecast.Assumptions(1,2,Collections.nCopies(7,new Forecast.Day(0,0,0,Integer.MAX_VALUE)));
        assertThrows(ServiceException.class,()->Replenishment.stress(max,false));
    }
}
