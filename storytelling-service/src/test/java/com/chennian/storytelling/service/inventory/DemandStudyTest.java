package com.chennian.storytelling.service.inventory;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DemandStudyTest {
    private static final LocalDate CUTOFF = LocalDate.of(2026, 12, 28);

    @Test
    void futurePaymentsOnlyAffectScoresUntilTheNextForecast() {
        var sales = new int[56];
        Arrays.fill(sales, 0, 21, 2);
        Arrays.fill(sales, 21, 28, 6);
        var original = DemandStudy.evaluate(CUTOFF, sales);
        sales[28] = 35;
        var updated = DemandStudy.evaluate(CUTOFF, sales);
        assertEquals(8, updated.size());
        assertEquals(CUTOFF.minusWeeks(4), updated.getFirst().start());
        assertEquals(original.getFirst().prediction(), updated.getFirst().prediction());
        assertEquals(original.get(1).prediction(), updated.get(1).prediction());
        assertEquals(List.of(3, 3, 3, 3, 3, 3, 3), updated.get(1).prediction());
        assertEquals(7, updated.getFirst().remaining());
        assertEquals(14, updated.get(1).shortage());
        assertEquals(-14, updated.get(1).bias());
        assertEquals(50, updated.get(1).absoluteError());
        assertEquals(35, updated.get(2).prediction().getFirst());
    }

    @Test
    void unknownDaysExcludeBothMethodsButZeroIsAnObservation() {
        var sales = new int[56];
        assertEquals(8, DemandStudy.evaluate(CUTOFF, sales).size());
        sales[6] = -1;
        var scores = DemandStudy.evaluate(CUTOFF, sales);
        assertEquals(6, scores.size());
        assertEquals(CUTOFF.minusWeeks(3), scores.getFirst().start());
        sales[30] = -1;
        assertTrue(DemandStudy.evaluate(CUTOFF, sales).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> DemandStudy.evaluate(CUTOFF, new int[55]));
    }
}
