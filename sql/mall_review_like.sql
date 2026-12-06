-- Additive migration. Apply only after the mall core schema is installed.
CREATE TABLE IF NOT EXISTS mall_product_review_like (
    review_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (review_id, user_id),
    KEY idx_review_like_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
