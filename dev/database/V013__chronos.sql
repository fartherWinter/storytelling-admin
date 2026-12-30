-- One product revision covers every warehouse leg of the same document.
ALTER TABLE erp_inventory_log ADD COLUMN locked_after INT NOT NULL DEFAULT 0;
ALTER TABLE erp_product ADD COLUMN inventory_revision BIGINT NOT NULL DEFAULT 0;
CREATE TABLE IF NOT EXISTS erp_inventory_event (
    product_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    business_no VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    occurred_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (product_id, revision),
    UNIQUE KEY uk_event_document (business_no, product_id),
    FOREIGN KEY (business_no) REFERENCES erp_inventory_operation(business_no),
    FOREIGN KEY (product_id) REFERENCES erp_product(product_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_simulation (
    id CHAR(36) PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    assumptions JSON NOT NULL,
    created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3),
    KEY ix_scenario_owner (owner_id, created_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_simulation_branch (
    id CHAR(36) PRIMARY KEY,
    simulation_id CHAR(36) NOT NULL,
    quantity INT NOT NULL,
    rule_version INT NOT NULL,
    result JSON NOT NULL,
    UNIQUE KEY uk_branch (simulation_id, quantity),
    FOREIGN KEY (simulation_id) REFERENCES erp_simulation(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_transfer_plan (
    id CHAR(36) PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    source_id BIGINT NOT NULL,
    target_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    reason VARCHAR(200) NOT NULL,
    business_no VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    branch_id CHAR(36),
    state VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    executed_at DATETIME(3),
    KEY ix_plan_owner (owner_id, created_at),
    FOREIGN KEY (branch_id) REFERENCES erp_simulation_branch(id),
    CHECK (source_id <> target_id AND quantity > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS domain_event_outbox (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    published_at DATETIME(3),
    UNIQUE KEY uk_outbox_revision(product_id, revision),
    KEY ix_unsent (published_at, id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS report_inventory_fact (
    product_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    delta INT NOT NULL,
    occurred_at DATETIME(3) NOT NULL,
    PRIMARY KEY(product_id, revision, warehouse_id),
    KEY ix_fact_date(occurred_at)
) ENGINE=InnoDB;

INSERT INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,creator) VALUES
 (105,'经营时间机','erp:inventory:list',2,0,100,'chronos','erp/Chronos','acceptance'),
 (402,'调拨审核','workflow:transfer:review',2,2,400,'transfers','workflow/TransferInbox','acceptance')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT IGNORE INTO sys_role_menu(role_id,menu_id) VALUES (1,105),(1,402),(12,105),(13,402);
