package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.common.exception.ServiceException;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ForecastTest {
    @Test
    void compareFourBranchesWithoutChangingTheStartingPoint() {
        var initial = Map.of(1L, new Stock(80, 0));
        var days = new ArrayList<>(Collections.nCopies(7, new Forecast.Day(0, 0, 0, 0)));
        days.set(2, new Forecast.Day(0, 0, 0, 30));
        days.set(4, new Forecast.Day(0, 0, 45, 0));
        var scenario = new Forecast.Assumptions(1, 2, days);
        var results = List.of(0, 20, 30, 40).stream().map(q -> Forecast.run(initial, scenario, q)).toList();
        assertEquals(List.of(30L, 10L, 0L, 5L), results.stream().map(Forecast.Result::shortage).toList());
        assertEquals(new Forecast.Point(7, 5, 0, 0), results.get(2).points().getLast());
        assertEquals(80, initial.get(1L).quantity());
        assertThrows(ServiceException.class, () -> Forecast.run(initial, scenario, 81));
        assertThrows(ServiceException.class, () -> Forecast.run(Map.of(1L, new Stock(80, 60)), scenario, 30));
    }

    @Test
    void replayRejectsHalfATransferEvenAtTheFinalRevision() {
        var live = new HashMap<Long, Stock>();
        var legs = new ArrayList<InventoryLedger.Leg>();
        move(live, legs, 1, 1, 1, new Stock.Delta(80));
        move(live, legs, 2, 1, 3, new Stock.Delta(-30));
        assertThrows(ServiceException.class, () -> InventoryLedger.rebuild(legs, 2));
        move(live, legs, 2, 2, 3, new Stock.Delta(25));
        assertThrows(ServiceException.class, () -> InventoryLedger.rebuild(legs, 2));
    }

    @Test
    void replayTenThousandReceiptsIssuesCountsAndTransfers() {
        var random = new Random(20261230);
        var live = new HashMap<Long, Stock>();
        var events = new ArrayList<InventoryLedger.Leg>();
        for (int i = 1; i <= 10_000; i++) {
            long id = random.nextLong(1, 4);
            int available = live.getOrDefault(id, Stock.EMPTY).available();
            int quantity = random.nextInt(1, 40);
            int action = available < quantity ? 1 : random.nextInt(1, 5);
            move(live, events, i, id, action, action == 4 ? new Stock.Count(quantity) :
                    new Stock.Delta(action == 1 ? quantity : -quantity));
            if (action == 3) move(live, events, i, id % 3 + 1, action, new Stock.Delta(quantity));
            if (i % 500 == 0) assertEquals(live, InventoryLedger.rebuild(events, i));
        }
        events.removeFirst();
        assertThrows(ServiceException.class, () -> InventoryLedger.rebuild(events, 10_000));
    }

    private void move(Map<Long, Stock> live, List<InventoryLedger.Leg> events, long revision, long id,
                      int action, Stock.Change change) {
        var before = live.getOrDefault(id, Stock.EMPTY);
        var after = before.apply(change);
        live.put(id, after);
        events.add(new InventoryLedger.Leg(revision, "test-" + revision, null, action, id, "", before.quantity(),
                after.quantity() - before.quantity(), after.quantity(), 0, "", ""));
    }
}
