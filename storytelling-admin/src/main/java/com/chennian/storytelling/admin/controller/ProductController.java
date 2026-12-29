package com.chennian.storytelling.admin.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.bean.dto.InventoryMovement.Action;

import com.chennian.storytelling.common.annotation.EventTrack;
import com.chennian.storytelling.common.enums.BusinessType;
import com.chennian.storytelling.common.enums.ModelType;
import com.chennian.storytelling.common.enums.OperatorType;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chennian.storytelling.bean.model.Product;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.common.utils.PageParam;
import com.chennian.storytelling.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * @author chennian
 * @date 2023/5/20
 */
@RestController
@RequestMapping("/erp/product")
@Tag(name = "产品管理")
public class ProductController {

    private final ProductService productService;

    @Autowired
    private com.chennian.storytelling.service.InventoryService inventoryService;

    @SaCheckPermission("erp:product:list")
    @GetMapping("/categories")
    public ServerResponseEntity<List<Map<String, Object>>> categories() {
        return ServerResponseEntity.success(productService.categories());
    }

    @SaCheckPermission("erp:inventory:adjust")
    @PostMapping("/stock/{productId}")
    public ServerResponseEntity<Integer> adjustStock(@PathVariable("productId") Long productId,
                                                    @RequestBody InventoryMovement body) {
        if (!"in".equals(body.type()) && !"out".equals(body.type())) {
            return ServerResponseEntity.showFailMsg("请选择入库或出库");
        }
        Action action = "in".equals(body.type()) ? Action.IN : Action.OUT;
        InventoryMovement line = new InventoryMovement(body.businessNo(), productId, body.warehouseId(), null,
                body.quantity(), body.reason(), body.type());
        return ServerResponseEntity.success(inventoryService.post(action, List.of(line),
                SecurityUtils.getUserId(), SecurityUtils.getUserName()));
    }

    public ProductController(ProductService productService) {
        this.productService = productService;
    }
    
    /**
     * 查询产品列表
     */
    @SaCheckPermission("erp:product:list")
    @PostMapping("/page")
    @Operation(summary = "产品列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, operatorType = OperatorType.MANAGE, description = "产品列表")
    public ServerResponseEntity<IPage<Product>> page(Product product, PageParam<Product> page) {
        IPage<Product> productPage = productService.findByPage(page, product);
        return ServerResponseEntity.success(productPage);
    }

    /**
     * 获取产品详细信息
     */
    @SaCheckPermission("erp:product:list")
    @PostMapping("/info/{productId}")
    @Operation(summary = "产品详情")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, operatorType = OperatorType.MANAGE, description = "产品详情")
    public ServerResponseEntity<Product> info(@PathVariable("productId") Long productId) {
        Product product = productService.selectProductById(productId);
        return ServerResponseEntity.success(product);
    }

    /**
     * 新增产品
     */
    @SaCheckPermission("erp:product:add")
    @PostMapping("/add")
    @Operation(summary = "新增产品")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.INSERT, operatorType = OperatorType.MANAGE, description = "新增产品")
    public ServerResponseEntity<Integer> add(@Validated @RequestBody Product product) {
        return ServerResponseEntity.success(productService.insertProduct(product));
    }

    /**
     * 修改产品
     */
    @SaCheckPermission("erp:product:edit")
    @PostMapping("/update")
    @Operation(summary = "修改产品")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, operatorType = OperatorType.MANAGE, description = "修改产品")
    public ServerResponseEntity<Integer> update(@RequestBody Product product) {
        return ServerResponseEntity.success(productService.updateProduct(product));
    }

    /**
     * 删除产品
     */
    @SaCheckPermission("erp:product:remove")
    @PostMapping("/remove/{productIds}")
    @Operation(summary = "删除产品")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.DELETE, operatorType = OperatorType.MANAGE, description = "删除产品")
    public ServerResponseEntity<Integer> remove(@PathVariable("productIds") Long[] productIds) {
        return ServerResponseEntity.success(productService.deleteProductByIds(productIds));
    }

    /**
     * 产品状态修改
     */
    @SaCheckPermission("erp:product:edit")
    @PostMapping("/changeStatus")
    @Operation(summary = "产品状态修改")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, operatorType = OperatorType.MANAGE, description = "产品状态修改")
    public ServerResponseEntity<Integer> changeStatus(@RequestBody Product product) {
        return ServerResponseEntity.success(productService.updateProductStatus(product));
    }

    /**
     * 获取产品库存信息
     */
    @SaCheckPermission("erp:product:list")
    @PostMapping("/inventory/{productId}")
    @Operation(summary = "产品库存信息")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, operatorType = OperatorType.MANAGE, description = "产品库存信息")
    public ServerResponseEntity<Map<String, Object>> inventory(@PathVariable("productId") Long productId) {
        Map<String, Object> inventory = productService.getProductInventory(productId);
        return ServerResponseEntity.success(inventory);
    }

    /**
     * 获取产品销售记录
     */
    @SaCheckPermission("erp:product:list")
    @PostMapping("/sales/{productId}")
    @Operation(summary = "产品销售记录")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, operatorType = OperatorType.MANAGE, description = "产品销售记录")
    public ServerResponseEntity<List<Map<String, Object>>> salesRecords(@PathVariable("productId") Long productId) {
        List<Map<String, Object>> salesRecords = productService.getProductSalesRecords(productId);
        return ServerResponseEntity.success(salesRecords);
    }
}
