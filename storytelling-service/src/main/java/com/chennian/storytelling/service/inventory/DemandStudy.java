package com.chennian.storytelling.service.inventory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** A frozen eight-week series ending just before the decision date. Unknown days are -1. */
public final class DemandStudy {
    private DemandStudy() {}

    record Week(LocalDate start, int historyWeeks, List<Integer> prediction,
                long absoluteError, long bias, long shortage, int remaining) {}

    static List<Week> evaluate(LocalDate cutoff, int[] sales) {
        if (sales.length != 56 || Arrays.stream(sales).anyMatch(n -> n < -1)) {
            throw new IllegalArgumentException("需要连续八周的非负件数，未知日标为 -1");
        }
        var scores = new ArrayList<Week>();
        for (int start = 28; start < sales.length; start += 7) {
            if (Arrays.stream(sales, start - 28, start + 7).anyMatch(n -> n < 0)) continue;
            LocalDate week = cutoff.minusDays(sales.length - start);
            for (int history : List.of(1, 4)) {
                var prediction = new ArrayList<Integer>();
                long absolute = 0;
                long bias = 0;
                int supply = 0;
                for (int i = start; i < start + 7; i++) {
                    long sum = 0;
                    for (int w = 1; w <= history; w++) sum += sales[i - 7 * w];
                    int estimate = (int) ((sum + history / 2) / history);
                    prediction.add(estimate);
                    supply = Math.addExact(supply, estimate);
                    long error = (long) estimate - sales[i];
                    absolute += Math.abs(error);
                    bias += error;
                }
                // Both methods start with an empty target and a single transfer covering their weekly forecast.
                var actual = IntStream.range(start, start + 7).mapToObj(i -> new Forecast.Day(0, 0, 0, sales[i])).toList();
                var run = Forecast.run(Map.of(1L, new Stock(supply, 0)), new Forecast.Assumptions(1, 2, actual), supply);
                scores.add(new Week(week, history, List.copyOf(prediction), absolute, bias, run.shortage(),
                        run.points().getLast().target()));
            }
        }
        return scores;
    }

    /** Local export only: no buyer or order information crosses this boundary. */
    public static void main(String[] args) {
        var cutoff = LocalDate.parse(args[0]);
        int[] sales = Arrays.stream(args[1].split(",")).mapToInt(Integer::parseInt).toArray();
        System.out.println("start,historyWeeks,absoluteError,bias,shortage,remaining");
        for (Week week : evaluate(cutoff, sales)) {
            System.out.printf("%s,%d,%d,%d,%d,%d%n", week.start, week.historyWeeks,
                    week.absoluteError, week.bias, week.shortage, week.remaining);
        }
    }
}
