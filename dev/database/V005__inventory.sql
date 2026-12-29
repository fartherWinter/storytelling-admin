CREATE TABLE IF NOT EXISTS erp_warehouse (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    warehouse_code VARCHAR(64) NOT NULL UNIQUE,
    warehouse_name VARCHAR(100) NOT NULL,
    warehouse_type INT,
    address VARCHAR(500),
    contact_person VARCHAR(100),
    contact_phone VARCHAR(30),
    area DOUBLE,
    capacity DOUBLE,
    status INT NOT NULL DEFAULT 1,
    is_default INT NOT NULL DEFAULT 0,
    remark VARCHAR(500),
    create_by BIGINT,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by BIGINT,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;

INSERT INTO erp_warehouse (warehouse_code, warehouse_name, is_default)
VALUES ('A', 'A 仓', 1), ('B', 'B 仓', 0)
ON DUPLICATE KEY UPDATE id = id;

CREATE TABLE IF NOT EXISTS erp_inventory (
    inventory_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    location_code VARCHAR(64),
    quantity INT NOT NULL DEFAULT 0,
    locked_quantity INT NOT NULL DEFAULT 0,
    available_quantity INT NOT NULL DEFAULT 0,
    unit VARCHAR(20),
    cost DECIMAL(16,2),
    batch_no VARCHAR(64),
    production_date DATE,
    expiry_date DATE,
    status CHAR(1) NOT NULL DEFAULT '0',
    version INT NOT NULL DEFAULT 0,
    remark VARCHAR(500),
    create_by VARCHAR(100),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(100),
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_stock_product_warehouse (product_id, warehouse_id),
    CONSTRAINT fk_stock_product FOREIGN KEY (product_id) REFERENCES erp_product(product_id),
    CONSTRAINT fk_stock_warehouse FOREIGN KEY (warehouse_id) REFERENCES erp_warehouse(id),
    CHECK (quantity >= 0 AND available_quantity >= 0 AND locked_quantity >= 0
           AND quantity = available_quantity + locked_quantity)
) ENGINE=InnoDB;

-- One transaction claims a number, posts every affected line and marks it complete.
CREATE TABLE IF NOT EXISTS erp_inventory_operation (
    business_no VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    request_body TEXT NOT NULL,
    operator_id BIGINT NOT NULL,
    affected_rows INT NOT NULL DEFAULT 0,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_inventory_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    product_code VARCHAR(64) NOT NULL,
    warehouse_id BIGINT NOT NULL,
    warehouse_name VARCHAR(100) NOT NULL,
    operation_type INT NOT NULL,
    before_quantity INT NOT NULL,
    after_quantity INT NOT NULL,
    change_quantity INT NOT NULL,
    document_type INT,
    document_number VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason VARCHAR(200),
    remark VARCHAR(500),
    operator_id BIGINT NOT NULL,
    operator_name VARCHAR(100) NOT NULL,
    operation_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_movement_line (document_number, product_id, warehouse_id),
    KEY ix_movement_product (product_id, warehouse_id, id),
    CONSTRAINT fk_movement_operation FOREIGN KEY (document_number) REFERENCES erp_inventory_operation(business_no),
    CHECK (after_quantity >= 0 AND before_quantity >= 0 AND change_quantity = after_quantity - before_quantity)
) ENGINE=InnoDB;
