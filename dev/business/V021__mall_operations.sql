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
