CREATE TABLE IF NOT EXISTS wf_trade_approval (
    order_id CHAR(36) NOT NULL, revision INT NOT NULL,
    instance_id VARCHAR(64) UNIQUE, applicant_id BIGINT NOT NULL, snapshot JSON NOT NULL,
    state VARCHAR(15) NOT NULL, reviewer_id BIGINT, comment VARCHAR(500),
    created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), decided_at DATETIME(3),
    PRIMARY KEY (order_id,revision),
    CHECK (reviewer_id IS NULL OR reviewer_id <> applicant_id)
) ENGINE=InnoDB;
