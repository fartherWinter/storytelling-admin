package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.common.exception.ServiceException;

/** A position is immutable: the same transition is used in a transaction and in a simulation. */
public record Stock(int quantity, int locked) {
    public static final Stock EMPTY = new Stock(0, 0);

    public sealed interface Change permits Delta, Count {}
    public record Delta(int amount) implements Change {}
    public record Count(int actual) implements Change {}

    public Stock {
        if (locked < 0 || quantity < locked) throw new ServiceException("可用库存不足");
    }

    public int available() {
        return quantity - locked;
    }

    public Stock apply(Change change) {
        long next = switch (change) {
            case Delta(int amount) -> (long) quantity + amount;
            case Count(int actual) -> actual;
        };
        if (next > Integer.MAX_VALUE) throw new ServiceException("库存数量超出上限");
        if (next < locked) throw new ServiceException("可用库存不足");
        return new Stock((int) next, locked);
    }
}
