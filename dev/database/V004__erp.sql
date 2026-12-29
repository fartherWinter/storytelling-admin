CREATE TABLE IF NOT EXISTS erp_customer_followup (
    followup_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    followup_type VARCHAR(16) NOT NULL,
    followup_content VARCHAR(1000) NOT NULL,
    followup_result VARCHAR(500),
    followup_person VARCHAR(100) NOT NULL,
    followup_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    next_followup_time DATETIME,
    remark VARCHAR(500),
    create_by VARCHAR(100) NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY ix_followup_customer (customer_id, followup_time),
    CONSTRAINT fk_followup_customer FOREIGN KEY (customer_id) REFERENCES erp_customer(customer_id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_product_category (
    category_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    category_name VARCHAR(100) NOT NULL UNIQUE
) ENGINE=InnoDB;

INSERT INTO erp_product_category (category_name)
VALUES ('原材料'), ('成品'), ('配件'), ('其他')
ON DUPLICATE KEY UPDATE category_id = category_id;

CREATE TABLE IF NOT EXISTS erp_product (
    product_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_code VARCHAR(64) NOT NULL UNIQUE,
    product_name VARCHAR(200) NOT NULL,
    category_id BIGINT,
    specification VARCHAR(200),
    unit VARCHAR(20),
    purchase_price DECIMAL(16,2) NOT NULL DEFAULT 0,
    sale_price DECIMAL(16,2) NOT NULL DEFAULT 0,
    min_stock INT NOT NULL DEFAULT 0,
    max_stock INT NOT NULL DEFAULT 2147483647,
    status INT NOT NULL DEFAULT 1,
    remark VARCHAR(500),
    create_by VARCHAR(100),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(100),
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_product_category FOREIGN KEY (category_id) REFERENCES erp_product_category(category_id),
    CHECK (min_stock >= 0 AND max_stock > min_stock),
    CHECK (purchase_price >= 0 AND sale_price >= 0),
    CHECK (status IN (0, 1))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS erp_supplier (
    supplier_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    supplier_code VARCHAR(64) NOT NULL UNIQUE,
    supplier_name VARCHAR(200) NOT NULL,
    contact_person VARCHAR(100),
    contact_phone VARCHAR(30),
    email VARCHAR(100),
    address VARCHAR(500),
    bank_account VARCHAR(64),
    bank_name VARCHAR(100),
    tax_number VARCHAR(64),
    supplier_type VARCHAR(32),
    status VARCHAR(16) NOT NULL DEFAULT 'active',
    remark VARCHAR(500),
    create_by VARCHAR(100),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(100),
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    CHECK (status IN ('active', 'inactive', 'cooperation'))
) ENGINE=InnoDB;
