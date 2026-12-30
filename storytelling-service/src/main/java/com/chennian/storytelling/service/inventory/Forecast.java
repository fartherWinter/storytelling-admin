package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.common.exception.ServiceException;
import java.util.*;

public final class Forecast {
    private Forecast() {}
    public record Day(int sourceIn, int targetIn, int sourceDemand, int targetDemand) {}
    public record Assumptions(long sourceId, long targetId, List<Day> days) {
        public Assumptions {
            if (sourceId == targetId || days == null || days.size() != 7 || days.stream().anyMatch(d ->
                    d == null || d.sourceDemand < 0 || d.targetDemand < 0 || d.sourceIn < 0 || d.targetIn < 0)) {
                throw new ServiceException("请选择不同仓库，并填写七天的非负需求和到货量");
            }
            days = List.copyOf(days);
        }
    }
    public record Point(int day, int source, int target, long shortage) {}
    public record Result(int quantity, long shortage, List<Point> points) {}

    public static Result run(Map<Long, Stock> balances, Assumptions inputs, int quantity) {
        if (quantity < 0) throw new ServiceException("调拨数量不能为负");
        Stock source = balances.getOrDefault(inputs.sourceId, Stock.EMPTY);
        Stock target = balances.getOrDefault(inputs.targetId, Stock.EMPTY);
        List<Point> points = new ArrayList<>();
        long shortage = 0;
        for (Day day : inputs.days) {
            source = source.apply(new Stock.Delta(day.sourceIn));
            target = target.apply(new Stock.Delta(day.targetIn));
            if (points.isEmpty()) {
                source = source.apply(new Stock.Delta(-quantity));
                target = target.apply(new Stock.Delta(quantity));
            }
            int a = Math.min(source.available(), day.sourceDemand);
            int b = Math.min(target.available(), day.targetDemand);
            source = source.apply(new Stock.Delta(-a));
            target = target.apply(new Stock.Delta(-b));
            long missing = (long) day.sourceDemand - a + day.targetDemand - b;
            shortage += missing;
            points.add(new Point(points.size() + 1, source.quantity(), target.quantity(), missing));
        }
        return new Result(quantity, shortage, points);
    }
}
