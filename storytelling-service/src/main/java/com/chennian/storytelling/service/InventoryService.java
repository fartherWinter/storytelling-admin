package com.chennian.storytelling.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.bean.dto.InventoryMovement.Action;
import com.chennian.storytelling.bean.model.Inventory;
import com.chennian.storytelling.bean.model.InventoryLog;
import com.chennian.storytelling.bean.vo.mall.InventoryStatisticsVO;
import com.chennian.storytelling.common.utils.PageParam;

import java.util.List;
import java.util.Map;

public interface InventoryService extends IService<Inventory> {
    IPage<Inventory> findByPage(PageParam<Inventory> page, Inventory inventory);
    Inventory selectInventoryById(Long inventoryId);
    List<Inventory> selectWarningInventory();
    List<InventoryLog> selectInventoryHistory(Long productId, Long warehouseId);
    InventoryStatisticsVO getInventoryStatistics();
    Map<String, Object> getInventoryAlerts();

    /** One business number identifies one atomic command, including all stocktake lines. */
    int post(Action action, List<InventoryMovement> lines, Long operatorId, String operatorName);
}
