package com.chennian.storytelling.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.bean.dto.InventoryMovement.Action;
import com.chennian.storytelling.bean.model.Inventory;
import com.chennian.storytelling.bean.model.InventoryLog;
import com.chennian.storytelling.bean.model.Product;
import com.chennian.storytelling.bean.model.Warehouse;
import com.chennian.storytelling.bean.vo.mall.InventoryStatisticsVO;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.utils.PageParam;
import com.chennian.storytelling.dao.InventoryLogMapper;
import com.chennian.storytelling.dao.InventoryMapper;
import com.chennian.storytelling.dao.ProductMapper;
import com.chennian.storytelling.service.InventoryService;
import com.chennian.storytelling.service.inventory.Stock;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class InventoryServiceImpl extends ServiceImpl<InventoryMapper, Inventory> implements InventoryService {
    private static final ObjectMapper JSON = new ObjectMapper();
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.chennian.storytelling.service.inventory.LotLedger lots;
    private final ProductMapper products;
    private final InventoryLogMapper logs;

    public InventoryServiceImpl(ProductMapper products, InventoryLogMapper logs) {
        this.products = products;
        this.logs = logs;
    }

    @Override
    public IPage<Inventory> findByPage(PageParam<Inventory> page, Inventory filter) {
        return baseMapper.stockPage(new Page<>(page.getCurrent(), page.getSize()), filter);
    }

    @Override
    public Inventory selectInventoryById(Long id) {
        Inventory filter = new Inventory();
        filter.setInventoryId(id);
        return baseMapper.stockPage(new Page<>(1, 1, false), filter).getRecords().stream().findFirst().orElse(null);
    }

    @Override
    public List<InventoryLog> selectInventoryHistory(Long productId, Long warehouseId) {
        return logs.selectList(new LambdaQueryWrapper<InventoryLog>()
                .eq(InventoryLog::getProductId, productId)
                .eq(warehouseId != null, InventoryLog::getWarehouseId, warehouseId)
                .orderByDesc(InventoryLog::getId));
    }

    @Override
    public List<Inventory> selectWarningInventory() {
        return baseMapper.stockWarnings();
    }

    @Override
    public Map<String, Object> getInventoryAlerts() {
        List<Inventory> warnings = selectWarningInventory();
        List<Inventory> low = warnings.stream().filter(row -> "1".equals(row.getStatus())).toList();
        List<Inventory> high = warnings.stream().filter(row -> "2".equals(row.getStatus())).toList();
        return Map.of("lowStockCount", low.size(), "lowStockList", low, "highStockCount", high.size(), "highStockList", high);
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryStatisticsVO getInventoryStatistics() {
        InventoryStatisticsVO result = baseMapper.stockStatistics();
        Map<String, Integer> counts = new HashMap<>();
        for (String status : List.of("0", "1", "2")) {
            counts.put(status, Math.toIntExact(count(new LambdaQueryWrapper<Inventory>().eq(Inventory::getStatus, status))));
        }
        result.setStatusDistribution(counts);
        result.setAverageQuantity(result.getProductCount() == 0 ? 0 : result.getTotalQuantity() / result.getProductCount());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int post(Action action, List<InventoryMovement> lines, Long operatorId, String operatorName) {
        String number = validate(action, lines);
        String body;
        try {
            body = action.name() + ":" + JSON.writeValueAsString(lines);
        } catch (JsonProcessingException invalid) {
            throw new ServiceException("库存单据格式不正确");
        }
        // The unique-key upsert blocks a concurrent retry until the first transaction commits or rolls back.
        baseMapper.claim(number, body, operatorId);
        Integer previous = baseMapper.previousResult(number, body, operatorId);
        if (previous == null) throw new ServiceException("业务编号已用于其他操作");
        if (previous > 0) return previous;
        if (action == Action.TRANSFER && baseMapper.approved(lines.getFirst(), operatorId) == null) {
            throw new ServiceException("调拨请先提交审批");
        }

        // Lock parent rows in a stable order, even when a destination stock row does not exist yet.
        Map<Long, Product> locked = new HashMap<>();
        for (Long id : lines.stream().map(InventoryMovement::productId).distinct().sorted().toList()) {
            Product product = products.lockProduct(id);
            if (product == null || !Integer.valueOf(1).equals(product.getStatus())) {
                throw new ServiceException("商品不存在或已停用");
            }
            locked.put(id, product);
        }
        for (InventoryMovement line : lines) {
            Product product = locked.get(line.productId());
            int quantity = line.quantity();
            Integer delta = switch (action) {
                case IN -> quantity;
                case OUT, TRANSFER -> -quantity;
                case ADJUST, STOCKTAKE -> null;
                case RESERVE, RELEASE -> 0;
            };
            record(action, line, product, line.warehouseId(), delta, operatorId, operatorName);
            if (action == Action.TRANSFER) {
                record(action, line, product, line.targetWarehouseId(), quantity, operatorId, operatorName);
            }
        }
        for (Long productId : locked.keySet()) {
            checkWrite(baseMapper.advanceRevision(productId));
            checkWrite(baseMapper.appendEvent(productId, number));
            checkWrite(baseMapper.enqueue(productId));
        }
        checkWrite(baseMapper.finish(number, lines.size()));
        return lines.size();
    }

    private static String validate(Action action, List<InventoryMovement> lines) {
        if (lines == null || lines.isEmpty() || lines.size() > 50 || lines.get(0) == null
                || (action != Action.STOCKTAKE && lines.size() != 1)) {
            throw new ServiceException("请提交有效的单据，单次盘点最多 50 行");
        }
        String number = lines.get(0).businessNo();
        if (number == null || !number.matches("[A-Za-z0-9._:-]{1,80}")) {
            throw new ServiceException("缺少有效的业务编号");
        }
        Set<String> positions = new HashSet<>();
        for (InventoryMovement line : lines) {
            if (line == null || !number.equals(line.businessNo()) || line.productId() == null || line.warehouseId() == null
                    || line.quantity() == null || line.quantity() < 0 || line.reason() != null && line.reason().length() > 200) {
                throw new ServiceException("请核对业务编号、商品、仓库、数量和原因");
            }
            if (line.quantity() == 0 && action != Action.ADJUST && action != Action.STOCKTAKE) {
                throw new ServiceException("出入库及调拨数量必须大于零");
            }
            if (!positions.add(line.productId() + ":" + line.warehouseId())) {
                throw new ServiceException("同批盘点不可重复提交同一商品和仓库");
            }
            if (action == Action.TRANSFER && (line.targetWarehouseId() == null || line.targetWarehouseId().equals(line.warehouseId()))) {
                throw new ServiceException("调拨需要选择不同的目标仓库");
            }
        }
        return number;
    }

    private void record(Action action, InventoryMovement line, Product product, Long warehouseId, Integer delta,
                        Long operatorId, String operatorName) {
        Warehouse warehouse = baseMapper.activeWarehouse(warehouseId);
        if (warehouse == null) throw new ServiceException("仓库不存在或已停用");
        Inventory stock = baseMapper.lockStock(product.getProductId(), warehouseId);
        if (stock == null) {
            stock = new Inventory();
            stock.setProductId(product.getProductId());
            stock.setWarehouseId(warehouseId);
            stock.setQuantity(0);
            stock.setLockedQuantity(0);
            stock.setCreateBy(operatorName);
        }
        int before = stock.getQuantity();
        Stock result = new Stock(before, stock.getLockedQuantity())
                .apply(delta == null ? new Stock.Count(line.quantity()) : new Stock.Delta(delta));
        if (action == Action.RESERVE || action == Action.RELEASE) {
            result = new Stock(before, Math.addExact(result.locked(), action == Action.RESERVE ? line.quantity() : -line.quantity()));
            stock.setLockedQuantity(result.locked());
        }
        int next = result.quantity();
        if (lots != null && next != before) lots.record(line, warehouseId, next - before, action);
        int available = result.available();
        stock.setQuantity(next);
        stock.setAvailableQuantity(available);
        stock.setStatus(available <= product.getMinStock() ? "1" : available >= product.getMaxStock() ? "2" : "0");
        stock.setUnit(product.getUnit());
        stock.setUpdateBy(operatorName);
        stock.setUpdateTime(new Date());
        checkWrite(stock.getInventoryId() == null ? baseMapper.insert(stock) : baseMapper.updateById(stock));

        InventoryLog log = new InventoryLog();
        log.setProductId(product.getProductId());
        log.setProductCode(product.getProductCode());
        log.setProductName(product.getProductName());
        log.setWarehouseId(warehouseId);
        log.setWarehouseName(warehouse.getWarehouseName());
        log.setDocumentNumber(line.businessNo());
        log.setOperationType(action.code);
        log.setBeforeQuantity(before);
        log.setAfterQuantity(next);
        log.setLockedAfter(result.locked());
        log.setChangeQuantity(next - before);
        log.setReason(line.reason());
        log.setOperatorId(operatorId);
        log.setOperatorName(operatorName);
        log.setOperationTime(LocalDateTime.now());
        checkWrite(logs.insert(log));
    }

    private static void checkWrite(int affected) {
        if (affected != 1) throw new ServiceException("库存写入失败，请重试");
    }
}
