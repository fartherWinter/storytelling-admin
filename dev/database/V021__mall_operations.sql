-- Mall stock and money stay in the storefront. One non-rejected case per order:
-- the current storefront sells a single SKU per order, with one full-lot return.
CREATE TABLE IF NOT EXISTS mall_aftercare (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    kind VARCHAR(12) NOT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    amount DECIMAL(16,2) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    reserved_order_id BIGINT GENERATED ALWAYS AS (IF(state='REJECTED',NULL,order_id)) STORED,
    UNIQUE KEY uk_aftercare_order(reserved_order_id),
    KEY ix_aftercare_state(state, id),
    FOREIGN KEY (order_id) REFERENCES mall_order(id),
    CHECK (kind IN ('RETURN','REFUND','EXCHANGE')),
    CHECK (state IN ('PENDING','REJECTED','RECEIVING','REFUNDING','REPLACING','REFUNDED','REPLACED')),
    CHECK ((kind='EXCHANGE' AND amount=0) OR (kind <> 'EXCHANGE' AND amount>0))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS mall_order_event (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    case_id BIGINT,
    action VARCHAR(16) NOT NULL,
    actor_id BIGINT NOT NULL,
    memo VARCHAR(500),
    carrier VARCHAR(64),
    tracking_no VARCHAR(100),
    refund_ref VARCHAR(100),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_order_tracking (carrier,tracking_no),
    UNIQUE KEY uk_order_refund (refund_ref),
    KEY ix_order_events (order_id,id),
    FOREIGN KEY (order_id) REFERENCES mall_order(id) ON DELETE CASCADE,
    FOREIGN KEY (case_id) REFERENCES mall_aftercare(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE INDEX ix_mall_order_payment ON mall_order(payment_time,id);
CREATE INDEX ix_mall_order_state ON mall_order(status,id);
CREATE INDEX ix_mall_review_state ON mall_product_review(status,id);

INSERT INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,creator) VALUES
 (8100,'商城',NULL,1,8,0,'/mall','Layout','acceptance'),
 (8101,'商城运营','mall:operations:view',2,1,8100,'operations','mall/Operations','acceptance')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT INTO sys_menu(id,name,permission,type,parent_id,visible,creator) VALUES
 (8111,'维护商品与 SKU','mall:catalog:edit',3,8101,1,'acceptance'),
 (8112,'订单发货','mall:order:ship',3,8101,1,'acceptance'),
 (8113,'处理售后','mall:aftercare:manage',3,8101,1,'acceptance'),
 (8114,'评价审核与回复','mall:review:manage',3,8101,1,'acceptance')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT role_id,id FROM sys_role CROSS JOIN sys_menu
WHERE ((role_id=1 OR role_key='mallops') AND id IN (8100,8101,8111,8112,8113,8114))
   OR (role_key='manager' AND id IN (8100,8101));

-- Local walk-through data. All rows originate from this migration, never from an existing buyer.
-- If a demo identifier is already in use, skip the complete set instead of altering it.
SET @mall_demo = NOT EXISTS (SELECT 1 FROM mall_user WHERE username='storytelling-p16-demo')
    AND NOT EXISTS (SELECT 1 FROM mall_category WHERE category_code='DEMO-P16')
    AND NOT EXISTS (SELECT 1 FROM mall_product WHERE product_code='DEMO-P16-BOOK')
    AND NOT EXISTS (SELECT 1 FROM mall_product_sku WHERE sku_code IN ('DEMO-P16-BLUE','DEMO-P16-GREEN'))
    AND NOT EXISTS (SELECT 1 FROM mall_order WHERE order_sn LIKE 'DEMO-P16-%');
INSERT INTO mall_user(username,password,nickname,source,status)
SELECT 'storytelling-p16-demo','!','示例顾客','p16-demo',0 WHERE @mall_demo;
SET @demo_buyer = LAST_INSERT_ID();
INSERT INTO mall_category(category_code,category_name,sort,create_by)
SELECT 'DEMO-P16','示例 · 文具',100,'p16-demo' WHERE @mall_demo;
SET @demo_category = LAST_INSERT_ID();
INSERT INTO mall_product(product_code,product_name,category_id,category_name,unit,sale_price,stock,create_by)
SELECT 'DEMO-P16-BOOK','示例 · 方格手账',@demo_category,'示例 · 文具','本',28.00,42,'p16-demo' WHERE @mall_demo;
SET @demo_book = LAST_INSERT_ID();
INSERT INTO mall_product_sku(product_id,sku_code,sku_name,sku_attributes,sale_price,stock,is_default,create_by)
SELECT @demo_book,'DEMO-P16-BLUE','海蓝','A5 · 120 页',28.00,24,1,'p16-demo' WHERE @mall_demo;
SET @demo_blue = LAST_INSERT_ID();
INSERT INTO mall_product_sku(product_id,sku_code,sku_name,sku_attributes,sale_price,stock,is_default,create_by)
SELECT @demo_book,'DEMO-P16-GREEN','松绿','A5 · 120 页',28.00,18,0,'p16-demo' WHERE @mall_demo;
SET @demo_green = LAST_INSERT_ID();
INSERT INTO mall_order(order_sn,user_id,status,total_amount,pay_amount,create_time,payment_time,delivery_time,receive_time)
SELECT CONCAT('DEMO-P16-',n),@demo_buyer,order_status,28*qty,28*qty,
       paid_at-INTERVAL 8 MINUTE,paid_at,
       IF(order_status>=2,paid_at+INTERVAL 3 HOUR,NULL),IF(order_status=3,paid_at+INTERVAL 2 DAY,NULL)
FROM (
    SELECT 1 n,3 order_status,2 qty,NOW()-INTERVAL 6 DAY paid_at
    UNION ALL SELECT 2,3,1,NOW()-INTERVAL 4 DAY
    UNION ALL SELECT 3,2,3,NOW()-INTERVAL 1 DAY
    UNION ALL SELECT 4,1,1,NOW()-INTERVAL 1 HOUR
) examples WHERE @mall_demo;
INSERT INTO mall_sub_order(order_id,order_sn,product_id,product_sku_id,product_name,product_price,product_quantity,total_amount,create_time)
SELECT id,order_sn,@demo_book,IF(order_sn IN ('DEMO-P16-1','DEMO-P16-4'),@demo_blue,@demo_green),
       '示例 · 方格手账',28,total_amount/28,total_amount,create_time
FROM mall_order WHERE @mall_demo AND user_id=@demo_buyer;
INSERT INTO mall_order_event(order_id,action,actor_id,carrier,tracking_no,created_at)
SELECT id,'SHIP',1,'示例速递',CONCAT(order_sn,'-WAYBILL'),delivery_time
FROM mall_order WHERE @mall_demo AND user_id=@demo_buyer AND delivery_time IS NOT NULL;
INSERT INTO mall_product_review(product_id,sku_id,order_id,user_id,user_nickname,content,rating,status,create_time)
SELECT @demo_book,s.product_sku_id,o.id,@demo_buyer,'示例顾客',
       IF(o.order_sn='DEMO-P16-1','纸张厚实，适合日常记录。','手账的书角在运输中压皱了。'),
       IF(o.order_sn='DEMO-P16-1',5,2),IF(o.order_sn='DEMO-P16-1',1,0),o.receive_time+INTERVAL 2 HOUR
FROM mall_order o JOIN mall_sub_order s ON s.order_id=o.id
WHERE @mall_demo AND o.user_id=@demo_buyer AND o.status=3;
INSERT INTO mall_aftercare(order_id,kind,amount,reason,created_by)
SELECT id,'EXCHANGE',0,'示例 · 书角压皱，申请同规格换货',1 FROM mall_order
WHERE @mall_demo AND user_id=@demo_buyer AND order_sn='DEMO-P16-2';
INSERT INTO mall_order_event(order_id,case_id,action,actor_id,memo)
SELECT a.order_id,a.id,'OPEN',1,a.reason FROM mall_aftercare a JOIN mall_order o ON o.id=a.order_id
WHERE @mall_demo AND o.user_id=@demo_buyer;
