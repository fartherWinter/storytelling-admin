CREATE TABLE IF NOT EXISTS mall_user (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    nickname VARCHAR(100),
    email VARCHAR(160),
    mobile VARCHAR(32),
    openid VARCHAR(128),
    unionid VARCHAR(128),
    source VARCHAR(32),
    avatar_url VARCHAR(500),
    status INT NOT NULL DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    last_login_time DATETIME
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS mall_category (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    category_name VARCHAR(100) NOT NULL,
    category_code VARCHAR(64) NOT NULL UNIQUE,
    parent_id BIGINT NOT NULL DEFAULT 0,
    level INT NOT NULL DEFAULT 1,
    icon VARCHAR(500), image VARCHAR(500), description TEXT,
    sort INT NOT NULL DEFAULT 0,
    status INT NOT NULL DEFAULT 1, is_show INT NOT NULL DEFAULT 1,
    keywords VARCHAR(255), remark VARCHAR(500),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    create_by VARCHAR(100), update_by VARCHAR(100)
) ENGINE=InnoDB;

INSERT INTO mall_category (category_code, category_name) VALUES ('OFFICE', '办公用品')
ON DUPLICATE KEY UPDATE id=id;

CREATE TABLE IF NOT EXISTS mall_product (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_code VARCHAR(64) NOT NULL UNIQUE,
    product_name VARCHAR(200) NOT NULL,
    category_id BIGINT NOT NULL, category_name VARCHAR(100),
    brand_id BIGINT, brand_name VARCHAR(100), main_image VARCHAR(500), images TEXT,
    description TEXT, specification VARCHAR(255), unit VARCHAR(32),
    weight INT, volume INT, market_price DECIMAL(16,2), cost_price DECIMAL(16,2),
    sale_price DECIMAL(16,2) NOT NULL,
    stock INT NOT NULL DEFAULT 0, stock_warning INT NOT NULL DEFAULT 0,
    sales INT NOT NULL DEFAULT 0, views INT NOT NULL DEFAULT 0,
    status INT NOT NULL DEFAULT 1, is_recommend INT DEFAULT 0, is_hot INT DEFAULT 0, is_new INT DEFAULT 0,
    sort INT DEFAULT 0, keywords VARCHAR(255), tags VARCHAR(255), remark VARCHAR(500),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    create_by VARCHAR(100), update_by VARCHAR(100),
    CONSTRAINT fk_mall_category FOREIGN KEY (category_id) REFERENCES mall_category(id),
    CHECK (sale_price >= 0 AND stock >= 0),
    CHECK (status IN (0, 1, 2))
) ENGINE=InnoDB;

INSERT INTO mall_product (product_code, product_name, category_id, category_name, unit, sale_price)
SELECT 'OFFICE-A5', 'A5 方格笔记本', id, category_name, '本', 12.50
FROM mall_category WHERE category_code='OFFICE'
AND NOT EXISTS (SELECT 1 FROM mall_product WHERE product_code='OFFICE-A5');

CREATE TABLE IF NOT EXISTS mall_product_sku (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL,
    sku_code VARCHAR(100) NOT NULL UNIQUE,
    sku_name VARCHAR(200) NOT NULL,
    sku_attributes TEXT, sku_image VARCHAR(500),
    market_price DECIMAL(16,2), sale_price DECIMAL(16,2) NOT NULL, cost_price DECIMAL(16,2),
    stock INT NOT NULL DEFAULT 0, stock_warning INT NOT NULL DEFAULT 0,
    sales INT NOT NULL DEFAULT 0, weight INT, volume INT, barcode VARCHAR(100),
    status INT NOT NULL DEFAULT 1, is_default INT NOT NULL DEFAULT 0,
    sort INT NOT NULL DEFAULT 0, remark VARCHAR(500),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    create_by VARCHAR(100), update_by VARCHAR(100),
    default_product_id BIGINT GENERATED ALWAYS AS (CASE WHEN is_default=1 THEN product_id END) STORED,
    UNIQUE KEY uk_mall_default_sku (default_product_id),
    CONSTRAINT fk_sku_product FOREIGN KEY (product_id) REFERENCES mall_product(id),
    CHECK (stock >= 0 AND sale_price >= 0 AND market_price >= 0 AND cost_price >= 0),
    CHECK (status IN (0,1) AND is_default IN (0,1) AND is_default <= status)
) ENGINE=InnoDB;
