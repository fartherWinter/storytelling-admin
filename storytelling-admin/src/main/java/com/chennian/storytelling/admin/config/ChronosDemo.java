package com.chennian.storytelling.admin.config;

import com.chennian.storytelling.bean.dto.InventoryMovement;
import com.chennian.storytelling.service.InventoryService;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

@Configuration
@Profile("acceptance")
public class ChronosDemo {
    @Bean
    ApplicationRunner createDemonstrationProduct(JdbcTemplate db, InventoryService inventory, TransactionTemplate tx) {
        return args -> tx.executeWithoutResult(status -> {
            long source = db.queryForObject("SELECT id FROM erp_warehouse WHERE warehouse_code='A'", Long.class);
            long target = db.queryForObject("SELECT id FROM erp_warehouse WHERE warehouse_code='B'", Long.class);
            for (Sample sample : List.of(
                    new Sample("DEMO-NB-015", "方格手账 · 海蓝", "件", 10, 60, source, 80),
                    new Sample("DEMO-NB-016", "A5 横线笔记本", "本", 15, 80, target, 6),
                    new Sample("DEMO-PEN-012", "黑色中性笔 · 12 支装", "盒", 12, 90, source, 8),
                    new Sample("DEMO-DSK-021", "桌面文件架", "件", 5, 30, source, 3),
                    new Sample("DEMO-FL-310", "牛皮纸档案袋", "个", 20, 100, target, 120))) {
                if (db.queryForObject("SELECT COUNT(*) FROM erp_product WHERE product_code=?", Integer.class, sample.code) != 0) continue;
                db.update("""
                        INSERT INTO erp_product(product_code,product_name,unit,min_stock,max_stock,purchase_price,sale_price)
                        VALUES(?,?,?,?,?,16,28)
                        """, sample.code, sample.name, sample.unit, sample.min, sample.max);
                long id = db.queryForObject("SELECT product_id FROM erp_product WHERE product_code=?", Long.class, sample.code);
                inventory.post(InventoryMovement.Action.IN, List.of(new InventoryMovement("demo-in-" + id,
                        id, sample.warehouse, null, sample.quantity, "样品到货", "in")), 1L, "演示仓库");
                if ("DEMO-NB-015".equals(sample.code)) {
                    db.update("""
                        INSERT INTO erp_demand_mapping(sku_id,product_id,warehouse_id,effective_from,complete_from,created_by)
                        SELECT id,?,?,CURRENT_DATE-INTERVAL 60 DAY,CURRENT_DATE-INTERVAL 60 DAY,1
                        FROM mall_product_sku WHERE sku_code='DEMO-P16-BLUE' AND create_by='p16-demo'
                        """, id, target);
                }
            }
            if (db.queryForObject("SELECT COUNT(*) FROM erp_product WHERE product_code='CHRONOS-01'", Integer.class) != 0) return;
            db.update("""
                    INSERT INTO erp_product(product_code,product_name,unit,min_stock,max_stock,purchase_price,sale_price)
                    VALUES('CHRONOS-01','山岚 · 手冲咖啡壶','件',10,120,89,128)
                    """);
            long product = db.queryForObject("SELECT product_id FROM erp_product WHERE product_code='CHRONOS-01'", Long.class);
            inventory.post(InventoryMovement.Action.IN, List.of(new InventoryMovement("demo-in-" + product,
                    product, source, null, 100, "首批到货", "in")), 1L, "演示仓库");
            inventory.post(InventoryMovement.Action.OUT, List.of(new InventoryMovement("demo-out-" + product,
                    product, source, null, 20, "门店领用", "out")), 1L, "演示仓库");
        });
    }

    private record Sample(String code, String name, String unit, int min, int max, long warehouse, int quantity) {}
}
