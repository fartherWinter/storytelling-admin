CREATE TABLE IF NOT EXISTS sys_permission (
    permission_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    permission_name VARCHAR(100) NOT NULL,
    permission_code VARCHAR(128) NOT NULL,
    permission_type VARCHAR(32) NOT NULL,
    resource_url VARCHAR(255),
    parent_id BIGINT NOT NULL DEFAULT 0,
    sort_order INT NOT NULL DEFAULT 0,
    status CHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64), create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(64), update_time DATETIME,
    remark VARCHAR(500), icon VARCHAR(100), is_frame BOOLEAN DEFAULT FALSE,
    is_cache BOOLEAN DEFAULT FALSE, visible BOOLEAN DEFAULT TRUE,
    component VARCHAR(255), query VARCHAR(255),
    UNIQUE KEY uk_sys_permission_code (permission_code)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_role_permission (
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (role_id, permission_id)
) ENGINE=InnoDB;

INSERT INTO sys_post (post_id, post_code, post_name, post_sort, create_by)
SELECT 1, 'employee', '员工', 1, 'dev-bootstrap'
WHERE NOT EXISTS (SELECT 1 FROM sys_post WHERE post_id = 1 OR post_code = 'employee');

INSERT INTO sys_user_post (user_id, post_id)
SELECT 1, post_id FROM sys_post p WHERE post_code = 'employee'
AND NOT EXISTS (SELECT 1 FROM sys_user_post up WHERE up.user_id = 1 AND up.post_id = p.post_id);
