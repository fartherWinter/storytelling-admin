package com.chennian.storytelling.service;

import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.bean.dto.InventoryMovement.Action;
import com.chennian.storytelling.bean.model.Inventory;
import com.chennian.storytelling.bean.model.InventoryLog;
import com.chennian.storytelling.bean.model.Product;
import com.chennian.storytelling.bean.model.Warehouse;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.dao.InventoryLogMapper;
import com.chennian.storytelling.dao.InventoryMapper;
import com.chennian.storytelling.dao.ProductMapper;
import com.chennian.storytelling.service.impl.InventoryServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryPostingTest {
    private final InventoryMapper stocks = mock(InventoryMapper.class);
    private final InventoryLogMapper logs = mock(InventoryLogMapper.class);
    private final ProductMapper products = mock(ProductMapper.class);
    private final InventoryServiceImpl service = new InventoryServiceImpl(products, logs);
    private final Inventory stock = new Inventory();

    @BeforeEach
    void prepare() {
        ReflectionTestUtils.setField(service, "baseMapper", stocks);
        Product product = new Product();
        product.setProductId(5L);
        product.setStatus(1);
        product.setMinStock(2);
        product.setMaxStock(20);
        when(products.lockProduct(5L)).thenReturn(product);
        when(stocks.activeWarehouse(7L)).thenReturn(new Warehouse());
        stock.setInventoryId(10L);
        stock.setQuantity(12);
        stock.setLockedQuantity(4);
        stock.setAvailableQuantity(8);
        when(stocks.lockStock(5L, 7L)).thenReturn(stock);
        when(stocks.previousResult(eq("business-1"), anyString(), eq(42L))).thenReturn(0);
        when(stocks.updateById(any(Inventory.class))).thenReturn(1);
        when(stocks.finish("business-1", 1)).thenReturn(1);
        when(stocks.advanceRevision(5L)).thenReturn(1);
        when(stocks.appendEvent(5L, "business-1")).thenReturn(1);
        when(stocks.enqueue(5L)).thenReturn(1);
        when(logs.insert(any(InventoryLog.class))).thenReturn(1);
    }

    private int post(Action action, int quantity) {
        InventoryMovement line = new InventoryMovement("business-1", 5L, 7L, null, quantity, "test", null);
        return service.post(action, List.of(line), 42L, "operator");
    }

    @Test
    void reservesWithoutChangingPhysicalStockAndStillPublishesANewRevision() {
        post(Action.RESERVE, 6);
        assertEquals(12, stock.getQuantity());
        assertEquals(10, stock.getLockedQuantity());
        assertEquals(2, stock.getAvailableQuantity());
        var entry = ArgumentCaptor.forClass(InventoryLog.class);
        verify(logs).insert(entry.capture());
        assertEquals(0, entry.getValue().getChangeQuantity());
        assertEquals(10, entry.getValue().getLockedAfter());
        verify(stocks).advanceRevision(5L);
        verify(stocks).enqueue(5L);
    }

    @Test
    void invalidReservationsAndReleasesDoNotWriteTheLedger() {
        assertThrows(ServiceException.class, () -> post(Action.RESERVE, 9));
        assertThrows(ServiceException.class, () -> post(Action.RELEASE, 5));
        verifyNoInteractions(logs);
        verify(stocks, never()).updateById(any(Inventory.class));
    }

    @Test
    void absoluteCountPreservesReservationsAndJournalsOnlyTheDifference() {
        assertEquals(1, post(Action.STOCKTAKE, 6));
        assertEquals(6, stock.getQuantity());
        assertEquals(4, stock.getLockedQuantity());
        assertEquals(2, stock.getAvailableQuantity());
        assertEquals("1", stock.getStatus());
        ArgumentCaptor<InventoryLog> entry = ArgumentCaptor.forClass(InventoryLog.class);
        verify(logs).insert(entry.capture());
        assertEquals(-6, entry.getValue().getChangeQuantity());
        assertEquals(42L, entry.getValue().getOperatorId());
    }

    @Test
    void lockedStockCannotBeIssuedOrWrittenOffByAnAbsoluteAdjustment() {
        assertThrows(ServiceException.class, () -> post(Action.OUT, 9));
        assertThrows(ServiceException.class, () -> post(Action.ADJUST, 3));
        verify(stocks, never()).updateById(any(Inventory.class));
        verifyNoInteractions(logs);
    }

    @Test
    void overflowAndFailedJournalWritesCannotFinalizeAnOperation() {
        assertThrows(ServiceException.class, () -> post(Action.IN, Integer.MAX_VALUE));
        when(logs.insert(any(InventoryLog.class))).thenReturn(0);
        assertThrows(ServiceException.class, () -> post(Action.IN, 3));
        verify(stocks, never()).finish(anyString(), anyInt());
    }

    @Test
    void aReplayedOperationCannotChangeNewerStockOrCreateAnotherLog() {
        when(stocks.previousResult(eq("business-1"), anyString(), eq(42L))).thenReturn(1);
        assertEquals(1, post(Action.OUT, 8));
        verifyNoInteractions(products, logs);
        verify(stocks, never()).updateById(any(Inventory.class));
    }
}
