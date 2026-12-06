-- Development baseline only. No production data is imported or removed.
CREATE TABLE IF NOT EXISTS sys_dept (
    dept_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    parent_id BIGINT NOT NULL DEFAULT 0,
    ancestors VARCHAR(500) NOT NULL DEFAULT '0',
    dept_name VARCHAR(100) NOT NULL,
    order_num INT NOT NULL DEFAULT 0,
    leader VARCHAR(100),
    phone VARCHAR(30),
    email VARCHAR(100),
    status CHAR(1) NOT NULL DEFAULT '0',
    del_flag CHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(64),
    update_time DATETIME
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_user (
    user_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    dept_id BIGINT,
    user_name VARCHAR(50) NOT NULL,
    nick_name VARCHAR(100),
    user_type VARCHAR(2) NOT NULL DEFAULT '00',
    email VARCHAR(100),
    phone_number VARCHAR(30),
    sex INT,
    avatar VARCHAR(500),
    password VARCHAR(255) NOT NULL,
    salt VARCHAR(128) NOT NULL,
    status INT NOT NULL DEFAULT 0 COMMENT 'Legacy system user: 0 normal, 1 disabled',
    del_flag INT NOT NULL DEFAULT 0,
    login_ip VARCHAR(128),
    login_date DATETIME,
    pwd_update_date DATETIME,
    create_by VARCHAR(64),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(64),
    update_time DATETIME,
    remark VARCHAR(500),
    UNIQUE KEY uk_sys_user_name (user_name)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_role (
    role_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    role_name VARCHAR(100) NOT NULL,
    role_key VARCHAR(100) NOT NULL,
    role_sort INT NOT NULL DEFAULT 0,
    data_scope CHAR(1) NOT NULL DEFAULT '1',
    menu_check_strictly BOOLEAN NOT NULL DEFAULT TRUE,
    dept_check_strictly BOOLEAN NOT NULL DEFAULT TRUE,
    status CHAR(1) NOT NULL DEFAULT '0',
    del_flag CHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(64),
    update_time DATETIME,
    remark VARCHAR(500),
    role_type VARCHAR(30) DEFAULT 'SYSTEM',
    permissions TEXT,
    UNIQUE KEY uk_sys_role_key (role_key)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_menu (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    permission VARCHAR(100),
    type INT NOT NULL,
    sort INT NOT NULL DEFAULT 0,
    parent_id BIGINT NOT NULL DEFAULT 0,
    path VARCHAR(255),
    icon VARCHAR(100),
    component VARCHAR(255),
    component_name VARCHAR(100),
    status INT NOT NULL DEFAULT 1,
    visible BOOLEAN NOT NULL DEFAULT FALSE,
    keep_alive BOOLEAN NOT NULL DEFAULT FALSE,
    always_show BOOLEAN NOT NULL DEFAULT FALSE,
    creator VARCHAR(64),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updater VARCHAR(64),
    update_time DATETIME,
    deleted INT NOT NULL DEFAULT 0,
    KEY idx_sys_menu_parent (parent_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_post (
    post_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    post_code VARCHAR(64) NOT NULL,
    post_name VARCHAR(100) NOT NULL,
    post_sort INT NOT NULL DEFAULT 0,
    status CHAR(1) NOT NULL DEFAULT '0',
    create_by VARCHAR(64),
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(64),
    update_time DATETIME,
    remark VARCHAR(500)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    department_id BIGINT,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    effective_date DATETIME,
    expiry_date DATETIME,
    created_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_time DATETIME,
    created_by VARCHAR(64),
    updated_by VARCHAR(64),
    PRIMARY KEY (user_id, role_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_user_post (
    user_id BIGINT NOT NULL,
    post_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, post_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_role_menu (
    role_id BIGINT NOT NULL,
    menu_id BIGINT NOT NULL,
    PRIMARY KEY (role_id, menu_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS sys_role_dept (
    role_id BIGINT NOT NULL,
    dept_id BIGINT NOT NULL,
    PRIMARY KEY (role_id, dept_id)
) ENGINE=InnoDB;

INSERT INTO sys_dept (dept_id, dept_name, create_by)
SELECT 100, 'Local Development', 'dev-bootstrap'
WHERE NOT EXISTS (SELECT 1 FROM sys_dept WHERE dept_id = 100);

INSERT INTO sys_role (role_id, role_name, role_key, create_by)
SELECT 1, 'Local Administrator', 'admin', 'dev-bootstrap'
WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_id = 1);

INSERT INTO sys_user_role (user_id, role_id)
SELECT 1, 1 WHERE NOT EXISTS (
    SELECT 1 FROM sys_user_role WHERE user_id = 1 AND role_id = 1
);

INSERT INTO sys_menu (id, name, type, sort, parent_id, path, component, creator)
SELECT 100, 'ERP', 1, 1, 0, '/erp', 'Layout', 'dev-bootstrap'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE id = 100);

INSERT INTO sys_menu (id, name, permission, type, sort, parent_id, path, component, creator)
SELECT 101, 'Customers', 'erp:customer:list', 2, 1, 100, 'customer',
       'erp/CustomerManagement', 'dev-bootstrap'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE id = 101);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 1, id FROM sys_menu m
WHERE id IN (100, 101) AND NOT EXISTS (
    SELECT 1 FROM sys_role_menu rm WHERE rm.role_id = 1 AND rm.menu_id = m.id
);
