-- Separate from the legacy purchase/sales mappers. Every fulfilment has an
-- immutable link to a line, an inventory operation and an account entry.
CREATE TABLE IF NOT EXISTS erp_purchase_request (
    id CHAR(36) PRIMARY KEY, product_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL,
    quantity INT NOT NULL, reason VARCHAR(200) NOT NULL, owner_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    order_id CHAR(36) UNIQUE, CHECK (quantity > 0),
    FOREIGN KEY (product_id) REFERENCES erp_product(product_id),
    FOREIGN KEY (warehouse_id) REFERENCES erp_warehouse(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_trade_order (
    id CHAR(36) PRIMARY KEY, order_no VARCHAR(40) NOT NULL UNIQUE,
    kind VARCHAR(10) NOT NULL, state VARCHAR(15) NOT NULL, revision INT NOT NULL,
    owner_id BIGINT NOT NULL, partner_id BIGINT NOT NULL, partner_name VARCHAR(200) NOT NULL,
    delivery_on DATE NOT NULL, due_on DATE NOT NULL, reason VARCHAR(500) NOT NULL,
    total DECIMAL(20,2) NOT NULL, posted DECIMAL(20,2) NOT NULL DEFAULT 0,
    settled DECIMAL(20,2) NOT NULL DEFAULT 0,
    created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), completed_at DATETIME(3),
    close_note VARCHAR(200), closed_by BIGINT,
    CHECK (kind IN ('PURCHASE','SALE') AND total >= 0 AND posted BETWEEN 0 AND total AND settled >= 0),
    CHECK (state IN ('DRAFT','SUBMITTED','PENDING','REJECTED','APPROVED','PARTIAL','COMPLETED','CLOSED')),
    INDEX ix_trade_queue (kind,state,delivery_on), INDEX ix_trade_partner (kind,partner_id,created_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_trade_line (
    id BIGINT AUTO_INCREMENT PRIMARY KEY, order_id CHAR(36) NOT NULL, revision INT NOT NULL,
    product_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL, product_code VARCHAR(64) NOT NULL,
    product_name VARCHAR(200) NOT NULL, warehouse_name VARCHAR(100) NOT NULL, unit VARCHAR(20),
    price DECIMAL(16,2) NOT NULL, quantity INT NOT NULL, fulfilled INT NOT NULL DEFAULT 0,
    returned INT NOT NULL DEFAULT 0,
    FOREIGN KEY (order_id) REFERENCES erp_trade_order(id),
    FOREIGN KEY (product_id) REFERENCES erp_product(product_id),
    FOREIGN KEY (warehouse_id) REFERENCES erp_warehouse(id),
    UNIQUE KEY uk_trade_position (order_id,revision,product_id,warehouse_id),
    CHECK (price >= 0 AND quantity > 0 AND fulfilled BETWEEN 0 AND quantity AND returned BETWEEN 0 AND fulfilled)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_trade_review (
    order_id CHAR(36) NOT NULL, revision INT NOT NULL, snapshot JSON NOT NULL,
    state VARCHAR(15) NOT NULL, reviewer_id BIGINT, comment VARCHAR(500), instance_id VARCHAR(64),
    submitted_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), decided_at DATETIME(3),
    PRIMARY KEY (order_id,revision), FOREIGN KEY (order_id) REFERENCES erp_trade_order(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_trade_entry (
    id CHAR(36) PRIMARY KEY, order_id CHAR(36) NOT NULL,
    event_type VARCHAR(12) NOT NULL, amount DECIMAL(20,2) NOT NULL, actor_id BIGINT NOT NULL,
    actor_name VARCHAR(100) NOT NULL, note VARCHAR(200) NOT NULL, payload JSON NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (order_id) REFERENCES erp_trade_order(id),
    CHECK (event_type IN ('FULFILL','RETURN','SETTLE','REFUND') AND amount >= 0),
    INDEX ix_trade_entry (order_id,created_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_trade_movement (
    business_no VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    entry_id CHAR(36) NOT NULL, line_id BIGINT NOT NULL, quantity INT NOT NULL,
    original_no VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin,
    FOREIGN KEY (entry_id) REFERENCES erp_trade_entry(id),
    FOREIGN KEY (line_id) REFERENCES erp_trade_line(id),
    FOREIGN KEY (business_no) REFERENCES erp_inventory_operation(business_no),
    FOREIGN KEY (original_no) REFERENCES erp_trade_movement(business_no),
    CHECK (quantity > 0)
) ENGINE=InnoDB;

INSERT INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,creator) VALUES
 (6100,'进销存',NULL,1,3,0,'/trade','Layout','acceptance'),
 (6101,'采购管理','erp:purchase:list',2,1,6100,'purchases','trade/Purchases','acceptance'),
 (6102,'销售管理','erp:sales:list',2,2,6100,'sales','trade/Sales','acceptance'),
 (6103,'往来对账','erp:settlement:list',2,3,6100,'settlements','trade/Settlements','acceptance')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT INTO sys_menu(id,name,permission,type,parent_id,visible,creator) VALUES
 (6110,'发起采购需求','erp:purchase:request',3,6101,1,'acceptance'),
 (6111,'采销制单与提审','erp:trade:edit',3,6101,1,'acceptance'),
 (6112,'独立审核采销单','erp:trade:review',3,6101,1,'acceptance'),
 (6113,'分批收发与退货','erp:trade:fulfill',3,6101,1,'acceptance'),
 (6114,'收付与退款核销','erp:settlement:post',3,6103,1,'acceptance')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT 1,id FROM sys_menu WHERE id BETWEEN 6100 AND 6114 UNION ALL
SELECT 11,id FROM sys_menu WHERE id IN (6100,6101,6102,6111) UNION ALL
SELECT 12,id FROM sys_menu WHERE id IN (6100,6101,6102,6110,6113) UNION ALL
SELECT 13,id FROM sys_menu WHERE id IN (6100,6101,6102,6112) UNION ALL
SELECT role_id,id FROM sys_role CROSS JOIN sys_menu WHERE role_key='finance' AND id IN (6100,6101,6102,6103,6114) UNION ALL
SELECT role_id,id FROM sys_role CROSS JOIN sys_menu WHERE role_key='manager' AND id IN (6100,6101,6102,6103);

INSERT INTO report_template(template_name,template_type,data_source_type,description,create_by,create_time)
SELECT title,src,src,description,'trade',NOW() FROM (
 SELECT '采购订单明细' title,'purchase' src,'按建单日期查看采购数量与已收货金额' description
 UNION ALL SELECT '销售订单明细','sale','按建单日期查看销售数量与已发货金额'
 UNION ALL SELECT '采销履约','fulfillment','按实际收发或退货日期核对原单与库存业务号'
 UNION ALL SELECT '往来账龄','aging','按建单日期查看当前未结款、待退款和逾期天数'
 UNION ALL SELECT '库存周转','turnover','按件数统计外部出库 ÷ 期初期末平均库存；不含调拨，默认近 30 天'
) seeds WHERE NOT EXISTS (SELECT 1 FROM report_template t WHERE t.data_source_type=seeds.src);
