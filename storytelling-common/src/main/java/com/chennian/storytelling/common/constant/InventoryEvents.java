package com.chennian.storytelling.common.constant;

/** V1 messages carry the decimal ID of a committed inventory outbox row. */
public final class InventoryEvents {
    public static final String QUEUE = "chronos.inventory.v1";

    private InventoryEvents() {}
}
