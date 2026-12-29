-- Apply only to the independent workflow schema. Flowable owns its ACT_* tables.
CREATE TABLE IF NOT EXISTS wf_document (
    kind VARCHAR(24) NOT NULL,
    doc_id VARCHAR(128) NOT NULL,
    parent_id VARCHAR(128),
    payload LONGTEXT NOT NULL,
    PRIMARY KEY (kind, doc_id),
    INDEX wf_document_parent (kind, parent_id)
);

CREATE TABLE IF NOT EXISTS wf_form_revision (
    revision_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    form_id VARCHAR(128) NOT NULL,
    actor_id VARCHAR(64) NOT NULL,
    payload LONGTEXT NOT NULL,
    recorded_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX wf_revision_form (form_id, revision_id)
);

CREATE TABLE IF NOT EXISTS wf_approval (
    instance_id VARCHAR(64) PRIMARY KEY,
    form_id VARCHAR(128) NOT NULL UNIQUE,
    applicant_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX wf_approval_owner (applicant_id, created_at)
);

CREATE TABLE IF NOT EXISTS wf_approval_action (
    action_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    instance_id VARCHAR(64) NOT NULL,
    task_id VARCHAR(64),
    actor_id VARCHAR(64) NOT NULL,
    action_type VARCHAR(24) NOT NULL,
    target_id VARCHAR(64),
    note VARCHAR(1000),
    recorded_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (instance_id) REFERENCES wf_approval(instance_id),
    INDEX wf_approval_history (instance_id, action_id)
);
