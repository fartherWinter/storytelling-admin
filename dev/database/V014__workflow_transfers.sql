CREATE TABLE IF NOT EXISTS wf_transfer_approval (
    plan_id CHAR(36) PRIMARY KEY,
    instance_id VARCHAR(64) NOT NULL UNIQUE,
    applicant_id VARCHAR(64) NOT NULL,
    snapshot LONGTEXT NOT NULL,
    state VARCHAR(16) NOT NULL,
    reviewer_id VARCHAR(64),
    comment VARCHAR(500),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    decided_at DATETIME(3),
    KEY ix_transfer_queue(state, created_at),
    KEY ix_transfer_applicant(applicant_id, created_at)
) ENGINE=InnoDB;
