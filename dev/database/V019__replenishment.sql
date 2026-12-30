-- Effective intervals are [effective_from, effective_to). Stock stays in its own ledger.
CREATE TABLE erp_demand_mapping (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sku_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    effective_from DATE NOT NULL,
    complete_from DATE NOT NULL,
    effective_to DATE,
    created_by BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (sku_id) REFERENCES mall_product_sku(id),
    FOREIGN KEY (product_id) REFERENCES erp_product(product_id),
    FOREIGN KEY (warehouse_id) REFERENCES erp_warehouse(id),
    UNIQUE KEY uk_sku_start(sku_id,effective_from),
    KEY ix_target(warehouse_id,product_id),
    CHECK (effective_to IS NULL OR effective_to > effective_from)
) ENGINE=InnoDB;

ALTER TABLE erp_simulation
    ADD COLUMN run_key CHAR(36),
    ADD COLUMN run_name VARCHAR(80),
    ADD COLUMN pressure_tag VARCHAR(12),
    ADD COLUMN unit_fee DECIMAL(12,2),
    ADD COLUMN provenance JSON,
    ADD UNIQUE KEY uk_run_item(owner_id,run_key,product_id,pressure_tag),
    ADD KEY ix_history(owner_id,product_id,created_at);

-- Only one active choice per product of a saved run. New versions require a new run.
ALTER TABLE erp_transfer_plan
    ADD COLUMN run_key CHAR(36),
    ADD UNIQUE KEY uk_run_choice(owner_id,run_key,product_id);

INSERT INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,visible,creator)
VALUES (7100,'补货计划','erp:inventory:list',2,5,100,'planning','erp/Chronos',0,'acceptance'),
       (7101,'维护需求映射','erp:planning:map',3,1,7100,NULL,NULL,1,'acceptance'),
       (7102,'保存补货方案','erp:planning:run',3,2,7100,NULL,NULL,1,'acceptance');
INSERT INTO sys_role_menu(role_id,menu_id) VALUES (1,7100),(1,7101),(1,7102),(12,7100),(12,7101),(12,7102);
INSERT INTO sys_role_menu(role_id,menu_id) SELECT role_id,7100 FROM sys_role WHERE role_key='manager';
