-- Durable room metadata; session handles are process-local and never serialized.
CREATE TABLE IF NOT EXISTS conference_room (
    room_id VARCHAR(36) NOT NULL PRIMARY KEY,
    host_id BIGINT NOT NULL,
    room_name VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL,
    password_hash VARCHAR(100),
    details JSON NOT NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    KEY idx_conference_room_recent (created_at),
    KEY idx_conference_room_host (host_id, status)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS conference_message (
    message_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    room_id VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    content VARCHAR(2000) NOT NULL,
    sent_at BIGINT NOT NULL,
    KEY idx_conference_message_room (room_id, message_id),
    CONSTRAINT fk_conference_message_room FOREIGN KEY (room_id) REFERENCES conference_room (room_id) ON DELETE CASCADE
) ENGINE=InnoDB;
