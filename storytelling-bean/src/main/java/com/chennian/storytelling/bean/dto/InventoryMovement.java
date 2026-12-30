package com.chennian.storytelling.bean.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

/** Only quantities and locations are client-owned. Balances and audit fields are server-owned. */
public record InventoryMovement(
        @JsonAlias("documentNumber") String businessNo,
        Long productId,
        @JsonAlias("sourceWarehouseId") Long warehouseId,
        Long targetWarehouseId,
        @JsonAlias("transferQuantity") Integer quantity,
        String reason,
        String type) {

    public enum Action {
        IN(1), OUT(2), TRANSFER(3), STOCKTAKE(4), ADJUST(7), RESERVE(8), RELEASE(9);

        public final int code;
        Action(int code) { this.code = code; }
    }
}
