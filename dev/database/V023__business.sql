-- Shared workspace, WMS and business scenarios (main database only).
CREATE TABLE IF NOT EXISTS erp_notification (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, title VARCHAR(160) NOT NULL,
 path VARCHAR(255) NOT NULL, read_at DATETIME, created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
 INDEX ix_inbox(user_id,read_at,id));
CREATE TABLE IF NOT EXISTS erp_user_preference (
 user_id BIGINT PRIMARY KEY, favorites JSON NOT NULL, updated_at DATETIME ON UPDATE CURRENT_TIMESTAMP);
CREATE TABLE IF NOT EXISTS erp_document_link (
 source_no VARCHAR(100), target_no VARCHAR(100), relation VARCHAR(40), created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(source_no,target_no), INDEX ix_link_reverse(target_no));
CREATE TABLE IF NOT EXISTS erp_operation_audit (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, actor_id BIGINT NOT NULL, action VARCHAR(180) NOT NULL,
 reference_no VARCHAR(100), created_at DATETIME DEFAULT CURRENT_TIMESTAMP, INDEX ix_audit(actor_id,id));
CREATE TABLE IF NOT EXISTS erp_warehouse_zone (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, warehouse_id BIGINT NOT NULL, name VARCHAR(80) NOT NULL,
 UNIQUE(warehouse_id,name), FOREIGN KEY(warehouse_id) REFERENCES erp_warehouse(id));
CREATE TABLE IF NOT EXISTS erp_warehouse_location (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, zone_id BIGINT NOT NULL, code VARCHAR(64) NOT NULL UNIQUE,
 FOREIGN KEY(zone_id) REFERENCES erp_warehouse_zone(id));
CREATE TABLE IF NOT EXISTS erp_stock_lot (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, product_id BIGINT NOT NULL, batch_no VARCHAR(64) NOT NULL,
 expiry_date DATE, created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), UNIQUE(product_id,batch_no));
CREATE TABLE IF NOT EXISTS erp_stock_detail (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, lot_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL,
 location_id BIGINT NOT NULL DEFAULT 0, serial_no VARCHAR(80) NOT NULL DEFAULT '', quantity INT NOT NULL,
 active_serial VARCHAR(80) GENERATED ALWAYS AS(IF(serial_no<>'' AND quantity>0,serial_no,NULL)) STORED UNIQUE,
 CHECK(quantity>=0 AND (serial_no='' OR quantity<=1)), UNIQUE(lot_id,warehouse_id,location_id,serial_no),
 FOREIGN KEY(lot_id) REFERENCES erp_stock_lot(id));
CREATE TABLE IF NOT EXISTS erp_stock_trace (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, business_no VARCHAR(80) NOT NULL, detail_id BIGINT NOT NULL,
 delta INT NOT NULL, created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), INDEX ix_trace(business_no), INDEX ix_detail(detail_id));
CREATE TABLE IF NOT EXISTS erp_stock_instruction (
 business_no VARCHAR(80) PRIMARY KEY, product_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL,
 lot_id BIGINT, location_id BIGINT NOT NULL DEFAULT 0, serial_no VARCHAR(80) NOT NULL DEFAULT '',
 strategy VARCHAR(12) NOT NULL DEFAULT 'FEFO', actor_id BIGINT NOT NULL, payload JSON NOT NULL);
CREATE TABLE IF NOT EXISTS erp_stock_reservation (
 id CHAR(36) PRIMARY KEY, order_id CHAR(36) NOT NULL, line_id BIGINT NOT NULL, quantity INT NOT NULL,
 remaining INT NOT NULL, actor_id BIGINT NOT NULL, created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
 CHECK (quantity>0 AND remaining BETWEEN 0 AND quantity), INDEX ix_hold_line(line_id,remaining), INDEX ix_hold_order(order_id));
CREATE TABLE IF NOT EXISTS erp_pick_list (
 id CHAR(36) PRIMARY KEY, reservation_id CHAR(36) NOT NULL UNIQUE, wave VARCHAR(64), state VARCHAR(12) NOT NULL,
 created_by BIGINT NOT NULL, confirmed_by BIGINT, created_at DATETIME DEFAULT CURRENT_TIMESTAMP);
CREATE TABLE IF NOT EXISTS erp_shipment (
 id CHAR(36) PRIMARY KEY, pick_id CHAR(36) NOT NULL UNIQUE, carrier VARCHAR(60) NOT NULL, tracking_no VARCHAR(80) NOT NULL,
 signed_by VARCHAR(80), signed_at DATETIME, created_at DATETIME DEFAULT CURRENT_TIMESTAMP, UNIQUE(carrier,tracking_no));
CREATE TABLE IF NOT EXISTS erp_business_scenario (
 id CHAR(36) PRIMARY KEY, owner_id BIGINT NOT NULL, name VARCHAR(80) NOT NULL, horizon INT NOT NULL,
 parameters JSON NOT NULL, snapshot JSON NOT NULL, result JSON NOT NULL, cutoff DATETIME(3) NOT NULL,
 INDEX ix_scenario_history(owner_id,cutoff));
INSERT INTO erp_stock_lot(product_id,batch_no) SELECT DISTINCT product_id,'OPENING' FROM erp_inventory WHERE quantity>0
 ON DUPLICATE KEY UPDATE id=id;
INSERT IGNORE INTO erp_stock_detail(lot_id,warehouse_id,quantity)
 SELECT l.id,i.warehouse_id,i.quantity FROM erp_inventory i JOIN erp_stock_lot l ON l.product_id=i.product_id AND l.batch_no='OPENING' WHERE i.quantity>0;
INSERT INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,creator) VALUES
 (7900,'仓储中心',NULL,1,4,0,'/wms','Layout','business'),
 (7901,'库区与库位','erp:wms:list',2,1,7900,'locations','warehouse/Locations','business'),
 (7902,'批次与追溯','erp:wms:list',2,2,7900,'lots','warehouse/Lots','business'),
 (7903,'预留与拣货','erp:wms:pick',2,3,7900,'picking','warehouse/Picking','business'),
 (7904,'发运与签收','erp:wms:pick',2,4,7900,'shipments','warehouse/Shipping','business'),
 (7910,'经营决策',NULL,1,9,0,'/insights','Layout','business'),
 (7911,'经营推演','erp:insights:view',2,1,7910,'business','insights/Business','business'),
 (7920,'个人中心',NULL,1,1,0,'/desk','Layout','business'),
 (7921,'单据与消息','erp:desk:view',2,1,7920,'inbox','desk/Inbox','business')
 ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT INTO sys_menu(id,name,permission,type,parent_id,visible,creator) VALUES
 (7905,'仓储维护','erp:wms:edit',3,7901,1,'business'),(7906,'预留及发运','erp:wms:fulfill',3,7903,1,'business')
 ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
 SELECT role_id,id FROM sys_role CROSS JOIN sys_menu WHERE
 (role_id=1 AND id BETWEEN 7900 AND 7921) OR (role_key='keeper' AND id BETWEEN 7900 AND 7906)
 OR (role_key='manager' AND id IN (7900,7901,7902,7903,7904,7910,7911))
 OR (role_key IN ('operator','keeper','approver','manager','finance','mallops','reader') AND id IN (7920,7921));
