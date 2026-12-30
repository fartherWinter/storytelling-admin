-- Commercial documents point to the existing customer, stock and trade ledgers.
CREATE TABLE erp_crm_lead (
    id CHAR(36) PRIMARY KEY, company VARCHAR(200) NOT NULL, contact VARCHAR(100) NOT NULL,
    phone VARCHAR(30) NOT NULL UNIQUE, source VARCHAR(60) NOT NULL,
    owner_id BIGINT, customer_id BIGINT, stage VARCHAR(16) NOT NULL DEFAULT 'LEAD',
    expected DECIMAL(20,2) NOT NULL DEFAULT 0, follow_on DATE,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    FOREIGN KEY (customer_id) REFERENCES erp_customer(customer_id),
    KEY ix_lead_queue (owner_id,stage,follow_on),
    CHECK (expected >= 0 AND stage IN ('LEAD','OPPORTUNITY','QUOTED','WON','LOST'))
) ENGINE=InnoDB;

CREATE TABLE erp_crm_activity (
    id BIGINT PRIMARY KEY AUTO_INCREMENT, lead_id CHAR(36) NOT NULL,
    actor_id BIGINT NOT NULL, event_type VARCHAR(20) NOT NULL, note VARCHAR(500) NOT NULL,
    follow_on DATE, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (lead_id) REFERENCES erp_crm_lead(id), KEY ix_lead_history (lead_id,id)
) ENGINE=InnoDB;

CREATE TABLE erp_crm_contact (
    id BIGINT PRIMARY KEY AUTO_INCREMENT, customer_id BIGINT NOT NULL, name VARCHAR(100) NOT NULL,
    phone VARCHAR(30) NOT NULL, job VARCHAR(60), UNIQUE KEY uk_contact (customer_id,phone),
    FOREIGN KEY (customer_id) REFERENCES erp_customer(customer_id)
) ENGINE=InnoDB;

CREATE TABLE erp_customer_price (
    id BIGINT PRIMARY KEY AUTO_INCREMENT, customer_id BIGINT NOT NULL, product_id BIGINT NOT NULL,
    starts_on DATE NOT NULL, ends_on DATE NOT NULL, price DECIMAL(16,2) NOT NULL,
    created_by BIGINT NOT NULL, KEY ix_price_window(customer_id,product_id,starts_on,ends_on),
    FOREIGN KEY (customer_id) REFERENCES erp_customer(customer_id),
    FOREIGN KEY (product_id) REFERENCES erp_product(product_id),
    CHECK (price >= 0 AND starts_on <= ends_on)
) ENGINE=InnoDB;

CREATE TABLE erp_customer_credit (
    customer_id BIGINT PRIMARY KEY, amount DECIMAL(20,2) NOT NULL,
    updated_by BIGINT NOT NULL, updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    FOREIGN KEY (customer_id) REFERENCES erp_customer(customer_id), CHECK (amount >= 0)
) ENGINE=InnoDB;

CREATE TABLE erp_quotation (
    lead_id CHAR(36) NOT NULL, revision INT NOT NULL, product_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL, quantity INT NOT NULL, price DECIMAL(16,2) NOT NULL,
    starts_on DATE NOT NULL, ends_on DATE NOT NULL, note VARCHAR(300) NOT NULL,
    created_by BIGINT NOT NULL, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (lead_id,revision), FOREIGN KEY (lead_id) REFERENCES erp_crm_lead(id),
    FOREIGN KEY (product_id) REFERENCES erp_product(product_id),
    FOREIGN KEY (warehouse_id) REFERENCES erp_warehouse(id),
    CHECK (quantity > 0 AND price >= 0 AND starts_on <= ends_on)
) ENGINE=InnoDB;

CREATE TABLE erp_sale_contract (
    id CHAR(36) PRIMARY KEY, contract_no VARCHAR(40) NOT NULL UNIQUE,
    lead_id CHAR(36) NOT NULL UNIQUE, revision INT NOT NULL, delivery_on DATE NOT NULL,
    created_by BIGINT NOT NULL, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (lead_id,revision) REFERENCES erp_quotation(lead_id,revision)
) ENGINE=InnoDB;

CREATE TABLE erp_collection_plan (
    contract_id CHAR(36) NOT NULL, due_on DATE NOT NULL, amount DECIMAL(20,2) NOT NULL,
    PRIMARY KEY (contract_id,due_on), FOREIGN KEY (contract_id) REFERENCES erp_sale_contract(id),
    CHECK (amount >= 0)
) ENGINE=InnoDB;

CREATE TABLE erp_sale_release (
    order_id CHAR(36) PRIMARY KEY, contract_id CHAR(36) NOT NULL, quantity INT NOT NULL,
    FOREIGN KEY (order_id) REFERENCES erp_trade_order(id),
    FOREIGN KEY (contract_id) REFERENCES erp_sale_contract(id), CHECK (quantity > 0)
) ENGINE=InnoDB;

-- An open invitation exclusively reserves each request. Its approved supplier
-- allocations have their own purchase documents instead of a fake single order_id.
CREATE TABLE erp_rfq (
    id CHAR(36) PRIMARY KEY, rfq_no VARCHAR(40) NOT NULL UNIQUE, owner_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL, quantity INT NOT NULL,
    needed_on DATE NOT NULL, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), cancelled_at DATETIME(3),
    FOREIGN KEY (product_id) REFERENCES erp_product(product_id),
    FOREIGN KEY (warehouse_id) REFERENCES erp_warehouse(id), CHECK (quantity > 0)
) ENGINE=InnoDB;

ALTER TABLE erp_purchase_request ADD COLUMN rfq_id CHAR(36),
    ADD FOREIGN KEY (rfq_id) REFERENCES erp_rfq(id),
    ADD CONSTRAINT ck_request_source CHECK (order_id IS NULL OR rfq_id IS NULL);

CREATE TABLE erp_rfq_bid (
    rfq_id CHAR(36) NOT NULL, supplier_id BIGINT NOT NULL,
    price DECIMAL(16,2) NOT NULL, tax_rate DECIMAL(5,2) NOT NULL, delivery_on DATE NOT NULL,
    note VARCHAR(300) NOT NULL, PRIMARY KEY (rfq_id,supplier_id),
    FOREIGN KEY (rfq_id) REFERENCES erp_rfq(id),
    FOREIGN KEY (supplier_id) REFERENCES erp_supplier(supplier_id),
    CHECK (price >= 0 AND tax_rate BETWEEN 0 AND 100)
) ENGINE=InnoDB;

CREATE TABLE erp_rfq_award (
    order_id CHAR(36) PRIMARY KEY, rfq_id CHAR(36) NOT NULL, supplier_id BIGINT NOT NULL,
    contract_no VARCHAR(40) NOT NULL UNIQUE, quantity INT NOT NULL, reason VARCHAR(300) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (order_id) REFERENCES erp_trade_order(id),
    FOREIGN KEY (rfq_id,supplier_id) REFERENCES erp_rfq_bid(rfq_id,supplier_id),
    CHECK (quantity > 0)
) ENGINE=InnoDB;

INSERT INTO sys_role(role_name,role_key,data_scope,create_by) VALUES
 ('销售专员','sales_rep','3','commercial'),('采购专员','purchaser','3','commercial');
INSERT INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,creator) VALUES
 (7000,'客户关系',NULL,1,10,0,'/crm','Layout','commercial'),
 (7001,'线索与商机','erp:crm:list',2,1,7000,'leads','commercial/Leads','commercial'),
 (7002,'报价与价目表','erp:quote:list',2,2,7000,'quotations','commercial/Quotations','commercial'),
 (7003,'销售合同','erp:contract:list',2,4,6100,'contracts','commercial/Contracts','commercial'),
 (7010,'采购协同',NULL,1,11,0,'/procurement','Layout','commercial'),
 (7011,'询价与定标','erp:rfq:list',2,1,7010,'rfqs','commercial/Procurement','commercial'),
 (7012,'供应商绩效','erp:rfq:list',2,2,7010,'performance','commercial/Performance','commercial');
INSERT INTO sys_menu(id,name,permission,type,parent_id,visible,creator) VALUES
 (7021,'跟进、领取和转移线索','erp:crm:edit',3,7001,1,'commercial'),
 (7022,'维护报价和客户价格','erp:quote:edit',3,7002,1,'commercial'),
 (7023,'签约与分批转单','erp:contract:edit',3,7003,1,'commercial'),
 (7024,'调整信用额度','erp:contract:credit',3,7003,1,'commercial'),
 (7025,'询价和采购定标','erp:rfq:edit',3,7011,1,'commercial');
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.id FROM sys_role r CROSS JOIN sys_menu m WHERE
 (r.role_key='admin' AND m.creator='commercial') OR
 (r.role_key='manager' AND m.creator='commercial' AND m.type IN (1,2)) OR
 (r.role_key='finance' AND m.id IN (7003,7024)) OR
 (r.role_key IN ('operator','sales_rep') AND m.id IN (100,101,102,1011,6100,6102,6111,7000,7001,7002,7003,7021,7022,7023)) OR
 (r.role_key IN ('operator','purchaser') AND m.id IN (100,102,103,6100,6101,6111,7010,7011,7012,7025));
