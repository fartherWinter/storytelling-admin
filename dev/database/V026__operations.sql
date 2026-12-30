-- Operations use immutable document numbers. WIP and quarantine are outside sellable stock.
CREATE TABLE IF NOT EXISTS erp_ops_event (
 id CHAR(36) PRIMARY KEY, actor BIGINT NOT NULL, action VARCHAR(60) NOT NULL, payload TEXT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), completed BOOLEAN NOT NULL DEFAULT FALSE
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_employee (
 id CHAR(36) PRIMARY KEY, code VARCHAR(40) NOT NULL UNIQUE, name VARCHAR(100) NOT NULL,
 dept_id BIGINT NOT NULL, title VARCHAR(100) NOT NULL, skills VARCHAR(200) NOT NULL,
 rate DECIMAL(14,2) NOT NULL, hired DATE NOT NULL, ended DATE, user_id BIGINT UNIQUE,
 FOREIGN KEY (dept_id) REFERENCES sys_dept(dept_id), CHECK (rate>=0 AND (ended IS NULL OR ended>=hired))
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_workday (
 employee_id CHAR(36) NOT NULL, work_date DATE NOT NULL, hours DECIMAL(4,2) NOT NULL,
 PRIMARY KEY(employee_id,work_date), FOREIGN KEY(employee_id) REFERENCES erp_ops_employee(id), CHECK(hours BETWEEN 0 AND 24)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_center (
 id CHAR(36) PRIMARY KEY, name VARCHAR(100) NOT NULL UNIQUE, capacity INT NOT NULL, CHECK(capacity>0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_device (
 id CHAR(36) PRIMARY KEY, name VARCHAR(100) NOT NULL UNIQUE, center_id CHAR(36) NOT NULL, asset_id BIGINT UNIQUE,
 cycle_days INT NOT NULL, next_due DATE NOT NULL, state VARCHAR(16) DEFAULT 'READY',
 FOREIGN KEY(center_id) REFERENCES erp_ops_center(id), CHECK(cycle_days>0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_repair (
 id CHAR(36) PRIMARY KEY, device_id CHAR(36) NOT NULL, reason VARCHAR(200) NOT NULL,
 started DATETIME NOT NULL, ended DATETIME, resolution VARCHAR(200),
 FOREIGN KEY(device_id) REFERENCES erp_ops_device(id), CHECK(ended IS NULL OR ended>started)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_project (
 id CHAR(36) PRIMARY KEY, name VARCHAR(100) NOT NULL UNIQUE, lead_id CHAR(36) NOT NULL, sale_id CHAR(36) UNIQUE,
 budget DECIMAL(16,2) NOT NULL, deadline DATE NOT NULL, delivered DATE, acceptance_note VARCHAR(200),
 FOREIGN KEY(lead_id) REFERENCES erp_ops_employee(id), FOREIGN KEY(sale_id) REFERENCES erp_trade_order(id), CHECK (budget>=0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_task (
 id CHAR(36) PRIMARY KEY, project_id CHAR(36) NOT NULL, title VARCHAR(100) NOT NULL, kind VARCHAR(16) NOT NULL,
 employee_id CHAR(36) NOT NULL, predecessor CHAR(36), starts DATE NOT NULL, due DATE NOT NULL, finished DATE, result VARCHAR(200),
 FOREIGN KEY(project_id) REFERENCES erp_ops_project(id), FOREIGN KEY(employee_id) REFERENCES erp_ops_employee(id),
 FOREIGN KEY(predecessor) REFERENCES erp_ops_task(id), CHECK(due>=starts), INDEX (project_id,starts)
) ENGINE=InnoDB;
-- The single writer lock serializes graph edits, including two mutually recursive releases.
CREATE TABLE IF NOT EXISTS erp_ops_catalog (id INT PRIMARY KEY) ENGINE=InnoDB;
INSERT IGNORE INTO erp_ops_catalog(id) VALUES(1);
CREATE TABLE IF NOT EXISTS erp_ops_bom (
 id CHAR(36) PRIMARY KEY, product_id BIGINT NOT NULL, revision INT NOT NULL, active BOOLEAN NOT NULL,
 released DATETIME DEFAULT CURRENT_TIMESTAMP, UNIQUE(product_id,revision), FOREIGN KEY(product_id) REFERENCES erp_product(product_id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_part (
 bom_id CHAR(36) NOT NULL, product_id BIGINT NOT NULL, qty INT NOT NULL, mode VARCHAR(10) NOT NULL,
 PRIMARY KEY(bom_id,product_id), FOREIGN KEY(bom_id) REFERENCES erp_ops_bom(id),
 FOREIGN KEY(product_id) REFERENCES erp_product(product_id), CHECK(qty>0 AND mode IN ('BUY','MAKE','EXPLODE'))
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_route (
 bom_id CHAR(36) NOT NULL, seq INT NOT NULL, title VARCHAR(100) NOT NULL, center_id CHAR(36) NOT NULL, minutes INT NOT NULL,
 PRIMARY KEY(bom_id,seq), FOREIGN KEY(bom_id) REFERENCES erp_ops_bom(id), FOREIGN KEY(center_id) REFERENCES erp_ops_center(id), CHECK(minutes>0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_job (
 id CHAR(36) PRIMARY KEY, bom_id CHAR(36) NOT NULL, warehouse_id BIGINT NOT NULL, project_id CHAR(36), parent_id CHAR(36),
 qty INT NOT NULL, due DATE NOT NULL, state VARCHAR(20) NOT NULL, stage INT NOT NULL DEFAULT 1, device_id CHAR(36), employee_id CHAR(36),
 passed INT NOT NULL DEFAULT 0, scrapped INT NOT NULL DEFAULT 0, created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3),
 FOREIGN KEY(bom_id) REFERENCES erp_ops_bom(id), FOREIGN KEY(parent_id) REFERENCES erp_ops_job(id), FOREIGN KEY(project_id) REFERENCES erp_ops_project(id),
 FOREIGN KEY(warehouse_id) REFERENCES erp_warehouse(id), FOREIGN KEY(employee_id) REFERENCES erp_ops_employee(id),
 FOREIGN KEY(device_id) REFERENCES erp_ops_device(id), CHECK(qty>0 AND passed+scrapped<=qty), INDEX (state,due)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_need (
 job_id CHAR(36) NOT NULL, product_id BIGINT NOT NULL, qty INT NOT NULL, issued INT NOT NULL DEFAULT 0,
 price DECIMAL(16,2) NOT NULL, source_bom CHAR(36), purchase_id CHAR(36), child_id CHAR(36),
 PRIMARY KEY(job_id,product_id), FOREIGN KEY(job_id) REFERENCES erp_ops_job(id), FOREIGN KEY(product_id) REFERENCES erp_product(product_id),
 FOREIGN KEY(source_bom) REFERENCES erp_ops_bom(id), FOREIGN KEY(purchase_id) REFERENCES erp_purchase_request(id),
 FOREIGN KEY(child_id) REFERENCES erp_ops_job(id), CHECK(qty>0 AND issued>=0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_report (
 id CHAR(36) PRIMARY KEY, job_id CHAR(36) NOT NULL, seq INT NOT NULL, device_id CHAR(36), employee_id CHAR(36) NOT NULL,
 qty INT NOT NULL, minutes INT NOT NULL, reported DATETIME DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(job_id) REFERENCES erp_ops_job(id), UNIQUE(job_id,seq), CHECK(qty>0 AND minutes>0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_inspection (
 id CHAR(36) PRIMARY KEY, kind VARCHAR(16) NOT NULL, job_id CHAR(36), purchase_line BIGINT, lot VARCHAR(80) NOT NULL,
 product_id BIGINT NOT NULL, standard VARCHAR(200) NOT NULL, qty INT NOT NULL, passed INT NOT NULL DEFAULT 0,
 scrapped INT NOT NULL DEFAULT 0, state VARCHAR(20) DEFAULT 'PENDING', created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3),
 FOREIGN KEY(job_id) REFERENCES erp_ops_job(id), FOREIGN KEY(purchase_line) REFERENCES erp_trade_line(id),
 FOREIGN KEY(product_id) REFERENCES erp_product(product_id), CHECK(qty>0 AND passed>=0 AND scrapped>=0 AND passed+scrapped<=qty), INDEX(state,created_at)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_disposition (
 id CHAR(36) PRIMARY KEY, inspection_id CHAR(36) NOT NULL, action VARCHAR(16) NOT NULL, qty INT NOT NULL, note VARCHAR(200) NOT NULL,
 recorded DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), FOREIGN KEY(inspection_id) REFERENCES erp_ops_inspection(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_stock (
 business_no VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY, job_id CHAR(36) NOT NULL, action VARCHAR(12) NOT NULL,
 product_id BIGINT NOT NULL, qty INT NOT NULL, amount DECIMAL(20,2) NOT NULL, lot VARCHAR(80) NOT NULL,
 created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), FOREIGN KEY(business_no) REFERENCES erp_inventory_operation(business_no), INDEX(job_id,action)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_ops_charge (
 id CHAR(36) PRIMARY KEY, employee_id CHAR(36) NOT NULL, project_id CHAR(36), job_id CHAR(36), budget_id BIGINT, kind VARCHAR(12) NOT NULL,
 started DATETIME, ended DATETIME, amount DECIMAL(16,2) NOT NULL, advance DECIMAL(16,2) NOT NULL DEFAULT 0,
 note VARCHAR(200) NOT NULL, state VARCHAR(16) DEFAULT 'PENDING', owner_id BIGINT NOT NULL, reviewer_id BIGINT,
 comment VARCHAR(200), settled_by BIGINT, voucher VARCHAR(120), created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3),
 FOREIGN KEY(employee_id) REFERENCES erp_ops_employee(id), FOREIGN KEY(project_id) REFERENCES erp_ops_project(id),
 FOREIGN KEY(job_id) REFERENCES erp_ops_job(id), CHECK(amount>=0 AND advance>=0), INDEX(employee_id,started,ended)
) ENGINE=InnoDB;

INSERT INTO sys_role(role_name,role_key,data_scope,create_by) VALUES
 ('人事专员','personnel','3','operations'),('生产计划员','planner','3','operations'),('车间班长','foreman','3','operations'),
 ('质检员','inspector','3','operations'),('设备工程师','technician','3','operations'),('项目经理','projectlead','3','operations')
ON DUPLICATE KEY UPDATE role_key=VALUES(role_key);
INSERT INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,creator) VALUES
 (7400,'组织人事',NULL,1,11,0,'/people','Layout','operations'),(7401,'员工与日历','erp:people:view',2,1,7400,'employees','operations/People','operations'),
 (7500,'生产制造',NULL,1,12,0,'/mfg','Layout','operations'),(7501,'物料与工艺','erp:mfg:view',2,1,7500,'engineering','operations/Engineering','operations'),
 (7502,'生产计划','erp:mfg:plan',2,2,7500,'plans','operations/Plans','operations'),(7503,'车间工单','erp:mfg:jobs',2,3,7500,'jobs','operations/Jobs','operations'),
 (7600,'质量管理',NULL,1,13,0,'/qms','Layout','operations'),(7601,'检验与追溯','erp:qms:view',2,1,7600,'inspections','operations/Quality','operations'),
 (7700,'设备管理',NULL,1,14,0,'/maintenance','Layout','operations'),(7701,'设备与维保','erp:maintenance:view',2,1,7700,'devices','operations/Devices','operations'),
 (7800,'项目管理',NULL,1,15,0,'/projects','Layout','operations'),(7801,'项目交付','erp:projects:view',2,1,7800,'portfolio','operations/Projects','operations'),
 (7802,'工时与费用','erp:charges:view',2,2,7800,'charges','operations/Charges','operations')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT INTO sys_menu(id,name,permission,type,parent_id,visible,creator) VALUES
 (7410,'维护员工与费率','erp:people:edit',3,7401,1,'operations'), (7510,'发布物料与工艺','erp:mfg:edit',3,7501,1,'operations'),
 (7511,'下达生产计划','erp:mfg:release',3,7502,1,'operations'),(7512,'生产领补退料','erp:mfg:issue',3,7503,1,'operations'),
 (7513,'派工与报工','erp:mfg:work',3,7503,1,'operations'),(7610,'质检与处置','erp:qms:decide',3,7601,1,'operations'),
 (7710,'设备维保与领料','erp:maintenance:edit',3,7701,1,'operations'),(7810,'管理项目','erp:projects:edit',3,7801,1,'operations'),
 (7811,'填报工时费用','erp:charges:submit',3,7802,1,'operations'),(7812,'审批工时费用','erp:charges:review',3,7802,1,'operations'),
 (7813,'借款报销核销','erp:charges:settle',3,7802,1,'operations')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.id FROM sys_role r CROSS JOIN sys_menu m WHERE m.creator='operations' AND (
 r.role_key='admin' OR (r.role_key='manager' AND m.type<>3) OR (r.role_key='personnel' AND m.id IN (7400,7401,7410))
 OR (r.role_key='planner' AND m.id IN (7500,7501,7502,7503,7510,7511))
 OR (r.role_key='foreman' AND m.id IN (7500,7503,7513,7800,7802,7811)) OR (r.role_key='keeper' AND m.id IN (7500,7503,7512))
 OR (r.role_key='inspector' AND m.id IN (7600,7601,7610)) OR (r.role_key='technician' AND m.id IN (7700,7701,7710))
 OR (r.role_key='projectlead' AND m.id IN (7800,7801,7802,7810,7811)) OR (r.role_key='operator' AND m.id IN (7800,7802,7811))
 OR (r.role_key='approver' AND m.id IN (7800,7802,7812)) OR (r.role_key='finance' AND m.id IN (7800,7802,7813))
);
