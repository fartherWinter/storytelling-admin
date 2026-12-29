CREATE TABLE IF NOT EXISTS mall_product_favorite (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(200), product_image VARCHAR(500), product_price DECIMAL(16,2),
    group_id BIGINT, group_name VARCHAR(100), remark VARCHAR(500),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_favorite (user_id, product_id),
    CONSTRAINT fk_favorite_user FOREIGN KEY (user_id) REFERENCES mall_user(id),
    CONSTRAINT fk_favorite_product FOREIGN KEY (product_id) REFERENCES mall_product(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS mall_order (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_sn VARCHAR(80) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    status INT NOT NULL DEFAULT 0,
    total_amount DECIMAL(16,2), pay_amount DECIMAL(16,2), freight_amount DECIMAL(16,2), pay_type INT,
    receiver_name VARCHAR(100), receiver_phone VARCHAR(32), receiver_province VARCHAR(100),
    receiver_city VARCHAR(100), receiver_region VARCHAR(100), receiver_detail_address VARCHAR(500), note VARCHAR(500),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    payment_time DATETIME, delivery_time DATETIME, receive_time DATETIME, comment_time DATETIME,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_order_user (id, user_id),
    CONSTRAINT fk_order_user FOREIGN KEY (user_id) REFERENCES mall_user(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS mall_sub_order (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    order_sn VARCHAR(80),
    product_id BIGINT NOT NULL,
    product_sku_id BIGINT,
    product_name VARCHAR(200), product_pic VARCHAR(500), product_price DECIMAL(16,2),
    product_quantity INT NOT NULL DEFAULT 1, total_amount DECIMAL(16,2),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    KEY ix_order_product (order_id, product_id),
    CONSTRAINT fk_line_order FOREIGN KEY (order_id) REFERENCES mall_order(id),
    CONSTRAINT fk_line_product FOREIGN KEY (product_id) REFERENCES mall_product(id),
    CONSTRAINT fk_line_sku FOREIGN KEY (product_sku_id) REFERENCES mall_product_sku(id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS mall_product_review (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL,
    sku_id BIGINT,
    order_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    user_nickname VARCHAR(100), user_avatar VARCHAR(500),
    content VARCHAR(2000) NOT NULL, images TEXT, video VARCHAR(500),
    rating DECIMAL(3,2) NOT NULL, quality_rating DECIMAL(3,2), logistics_rating DECIMAL(3,2), service_rating DECIMAL(3,2),
    review_type INT, is_anonymous INT NOT NULL DEFAULT 0, has_image INT DEFAULT 0, has_video INT DEFAULT 0,
    like_count INT NOT NULL DEFAULT 0, reply_count INT NOT NULL DEFAULT 0,
    merchant_reply VARCHAR(2000), merchant_reply_time DATETIME,
    status INT NOT NULL DEFAULT 0,
    audit_remark VARCHAR(500), audit_time DATETIME, audit_by VARCHAR(100),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_review_purchase (order_id, product_id, user_id),
    KEY ix_reviews_product_status (product_id, status, id),
    CONSTRAINT fk_review_order_user FOREIGN KEY (order_id, user_id) REFERENCES mall_order(id, user_id),
    CONSTRAINT fk_review_product FOREIGN KEY (product_id) REFERENCES mall_product(id),
    CONSTRAINT fk_review_sku FOREIGN KEY (sku_id) REFERENCES mall_product_sku(id),
    CHECK (rating BETWEEN 1 AND 5 AND like_count >= 0 AND status IN (0, 1, 2, 3))
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS mall_product_review_like (
    review_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (review_id, user_id),
    CONSTRAINT fk_like_review FOREIGN KEY (review_id) REFERENCES mall_product_review(id) ON DELETE CASCADE,
    CONSTRAINT fk_like_user FOREIGN KEY (user_id) REFERENCES mall_user(id)
) ENGINE=InnoDB;
