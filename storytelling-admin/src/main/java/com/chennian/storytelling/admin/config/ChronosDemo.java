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
            if (db.queryForObject("SELECT COUNT(*) FROM erp_product WHERE product_code='CHRONOS-01'", Integer.class) != 0) return;
            db.update("""
                    INSERT INTO erp_product(product_code,product_name,unit,min_stock,max_stock,purchase_price,sale_price)
                    VALUES('CHRONOS-01','山岚 · 手冲咖啡壶','件',10,120,89,128)
                    """);
            long product = db.queryForObject("SELECT product_id FROM erp_product WHERE product_code='CHRONOS-01'", Long.class);
            long source = db.queryForObject("SELECT id FROM erp_warehouse WHERE warehouse_code='A'", Long.class);
            inventory.post(InventoryMovement.Action.IN, List.of(new InventoryMovement("demo-in-" + product,
                    product, source, null, 100, "首批到货", "in")), 1L, "演示仓库");
            inventory.post(InventoryMovement.Action.OUT, List.of(new InventoryMovement("demo-out-" + product,
                    product, source, null, 20, "门店领用", "out")), 1L, "演示仓库");
        });
    }
}
