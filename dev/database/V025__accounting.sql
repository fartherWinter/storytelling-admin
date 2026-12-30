-- Single-company CNY ledger. The book is not active until a user verifies opening balances.
CREATE TABLE IF NOT EXISTS erp_fin_book (
 id INT PRIMARY KEY, name VARCHAR(100), currency CHAR(3) NOT NULL DEFAULT 'CNY',
 period CHAR(7), opened_at DATETIME(3), opened_by BIGINT
) ENGINE=InnoDB;
INSERT IGNORE INTO erp_fin_book(id) VALUES (1);
CREATE TABLE IF NOT EXISTS erp_fin_period (
 period CHAR(7) PRIMARY KEY, closed_at DATETIME(3), closed_by BIGINT
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_account (
 code VARCHAR(20) PRIMARY KEY, name VARCHAR(100) NOT NULL,
 category VARCHAR(12) NOT NULL, auxiliary VARCHAR(20) NOT NULL DEFAULT 'NONE',
 CHECK(category IN ('CASH','ASSET','LIABILITY','EQUITY','INCOME','EXPENSE'))
) ENGINE=InnoDB;
INSERT IGNORE INTO erp_fin_account (code,name,category,auxiliary) VALUES
 ('1001','库存现金','CASH','NONE'),('1002','银行存款','CASH','NONE'),
 ('1122','应收账款','ASSET','CUSTOMER'),('1123','预付账款','ASSET','SUPPLIER'),
 ('1405','库存商品','ASSET','WAREHOUSE'),('1601','固定资产','ASSET','NONE'),
 ('1602','累计折旧','ASSET','NONE'),('2202','应付账款','LIABILITY','SUPPLIER'),
 ('2203','预收账款','LIABILITY','CUSTOMER'),('2221','应交税费','LIABILITY','NONE'),
 ('4001','实收资本','EQUITY','NONE'),('4104','未分配利润','EQUITY','NONE'),
 ('5001','生产成本','ASSET','NONE'),('6001','主营业务收入','INCOME','NONE'),
 ('6051','其他业务收入','INCOME','NONE'),('6401','主营业务成本','EXPENSE','NONE'),
 ('6602','管理费用','EXPENSE','NONE'),('6711','资产处置损失','EXPENSE','NONE');
CREATE TABLE IF NOT EXISTS erp_fin_center (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(100) UNIQUE NOT NULL, department VARCHAR(100) NOT NULL
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_voucher (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, source VARCHAR(120) NOT NULL UNIQUE, period CHAR(7) NOT NULL,
 status VARCHAR(12) NOT NULL, memo VARCHAR(200) NOT NULL, actor BIGINT NOT NULL, reviewer BIGINT,
 poster BIGINT, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), posted_at DATETIME(3),
 INDEX ix_fin_post(period,status), FOREIGN KEY(period) REFERENCES erp_fin_period(period),
 CHECK(status IN ('DRAFT','APPROVED','POSTED','REJECTED'))
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_line (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, voucher_id BIGINT NOT NULL, account VARCHAR(20) NOT NULL,
 debit DECIMAL(20,2) NOT NULL, credit DECIMAL(20,2) NOT NULL,
 auxiliary VARCHAR(120) NOT NULL, department VARCHAR(100) NOT NULL, project VARCHAR(100) NOT NULL,
 cash_flow VARCHAR(16) NOT NULL, FOREIGN KEY(voucher_id) REFERENCES erp_fin_voucher(id),
 FOREIGN KEY(account) REFERENCES erp_fin_account(code), INDEX ix_fin_account(account,voucher_id),
 CHECK((debit>0 AND credit=0) OR (credit>0 AND debit=0))
) ENGINE=InnoDB;
-- Keep the opening cut by business key. Never infer a cutoff from a UUID ordering.
CREATE TABLE IF NOT EXISTS erp_fin_source (
 source VARCHAR(120) PRIMARY KEY, period CHAR(7) NOT NULL, opening BOOLEAN NOT NULL DEFAULT FALSE
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_open_item (
 order_id CHAR(36) PRIMARY KEY, order_no VARCHAR(40) NOT NULL, partner VARCHAR(200) NOT NULL,
 kind VARCHAR(10) NOT NULL, balance DECIMAL(20,2) NOT NULL
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_stock (
 product_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL, quantity INT NOT NULL, valuation DECIMAL(20,2) NOT NULL,
 PRIMARY KEY(product_id,warehouse_id), CHECK(quantity>=0 AND valuation>=0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_cost (
 log_id BIGINT PRIMARY KEY, business_no VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 product_id BIGINT NOT NULL, warehouse_id BIGINT NOT NULL, period CHAR(7) NOT NULL, quantity INT NOT NULL,
 cost DECIMAL(20,2) NOT NULL, revenue DECIMAL(20,2), remaining INT NOT NULL, remainder DECIMAL(20,2) NOT NULL,
 INDEX ix_fin_original(business_no), INDEX ix_fin_period(period,product_id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_cash (
 id CHAR(36) PRIMARY KEY, period CHAR(7) NOT NULL, account VARCHAR(20) NOT NULL, target VARCHAR(20),
 kind VARCHAR(12) NOT NULL, partner_id BIGINT, partner VARCHAR(200), amount DECIMAL(20,2) NOT NULL,
 unapplied DECIMAL(20,2) NOT NULL, note VARCHAR(200) NOT NULL, actor BIGINT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), CHECK(amount>0 AND unapplied BETWEEN 0 AND amount),
 FOREIGN KEY(account) REFERENCES erp_fin_account(code), FOREIGN KEY(target) REFERENCES erp_fin_account(code)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_allocation (
 entry_id CHAR(36) PRIMARY KEY, cash_id CHAR(36) NOT NULL, order_id CHAR(36) NOT NULL,
 order_no VARCHAR(40) NOT NULL, amount DECIMAL(20,2) NOT NULL, actor BIGINT NOT NULL,
 FOREIGN KEY(cash_id) REFERENCES erp_fin_cash(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_bank (
 reference_no VARCHAR(80) PRIMARY KEY, booked_on DATE NOT NULL, account VARCHAR(20) NOT NULL,
 amount DECIMAL(20,2) NOT NULL, note VARCHAR(200) NOT NULL, line_id BIGINT UNIQUE, matched_by BIGINT,
 FOREIGN KEY(line_id) REFERENCES erp_fin_line(id), FOREIGN KEY(account) REFERENCES erp_fin_account(code)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_invoice (
 number VARCHAR(64) PRIMARY KEY, period CHAR(7) NOT NULL, order_id CHAR(36) NOT NULL, order_no VARCHAR(40) NOT NULL,
 kind VARCHAR(10) NOT NULL, gross DECIMAL(20,2) NOT NULL, tax DECIMAL(20,2) NOT NULL, rate DECIMAL(6,3) NOT NULL,
 original_no VARCHAR(64), actor BIGINT NOT NULL, FOREIGN KEY(original_no) REFERENCES erp_fin_invoice(number),
 INDEX ix_fin_invoice_order(order_id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_budget (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, period VARCHAR(7) NOT NULL, department VARCHAR(100) NOT NULL,
 project VARCHAR(100) NOT NULL, account VARCHAR(20) NOT NULL, quota DECIMAL(20,2) NOT NULL,
 reserved DECIMAL(20,2) NOT NULL DEFAULT 0, spent DECIMAL(20,2) NOT NULL DEFAULT 0,
 UNIQUE KEY uk_fin_budget(period,department,project,account), FOREIGN KEY(account) REFERENCES erp_fin_account(code),
 CHECK(reserved>=0 AND spent>=0 AND reserved+spent<=quota)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_commitment (
 ref VARCHAR(100) PRIMARY KEY, budget_id BIGINT NOT NULL, amount DECIMAL(20,2) NOT NULL,
 spent DECIMAL(20,2) NOT NULL DEFAULT 0, closed BOOLEAN NOT NULL DEFAULT FALSE,
 FOREIGN KEY(budget_id) REFERENCES erp_fin_budget(id), CHECK(spent BETWEEN 0 AND amount)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_budget_log (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, budget_id BIGINT NOT NULL, ref VARCHAR(100) NOT NULL,
 action VARCHAR(16) NOT NULL, amount DECIMAL(20,2) NOT NULL, actor BIGINT NOT NULL, note VARCHAR(200) NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), FOREIGN KEY(budget_id) REFERENCES erp_fin_budget(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_asset (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, code VARCHAR(64) NOT NULL UNIQUE, name VARCHAR(120) NOT NULL,
 department VARCHAR(100) NOT NULL, keeper VARCHAR(100) NOT NULL, acquired_on DATE NOT NULL,
 original_value DECIMAL(20,2) NOT NULL, accumulated DECIMAL(20,2) NOT NULL DEFAULT 0,
 residual DECIMAL(20,2) NOT NULL, months INT NOT NULL, status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
 CHECK(original_value>residual AND residual>=0 AND months>0 AND accumulated BETWEEN 0 AND original_value-residual)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_asset_log (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, asset_id BIGINT NOT NULL, period CHAR(7) NOT NULL, action VARCHAR(16) NOT NULL,
 note VARCHAR(200) NOT NULL, amount DECIMAL(20,2) NOT NULL, actor BIGINT NOT NULL, depreciation_key VARCHAR(40) UNIQUE,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), FOREIGN KEY(asset_id) REFERENCES erp_fin_asset(id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS erp_fin_request (
 id CHAR(36) PRIMARY KEY, actor BIGINT NOT NULL, operation VARCHAR(60) NOT NULL,
 payload TEXT NOT NULL, result TEXT, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;

INSERT IGNORE INTO sys_role(role_name,role_key,data_scope,create_by) VALUES
 ('出纳','cashier','3','acceptance'),('会计','accountant','3','acceptance'),('财务主管','finance_lead','1','acceptance');
INSERT IGNORE INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,creator) VALUES
 (7200,'财务管理',NULL,1,6,0,'/accounting','Layout','acceptance'),
 (7201,'账套与期初','erp:accounting:book',2,1,7200,'book','accounting/Books','acceptance'),
 (7202,'存货成本与毛利','erp:accounting:cost',2,2,7200,'cost','accounting/Books','acceptance'),
 (7203,'资金与核销','erp:accounting:cash',2,3,7200,'cash','accounting/Cash','acceptance'),
 (7204,'银行对账','erp:accounting:bank',2,4,7200,'bank','accounting/Cash','acceptance'),
 (7205,'发票与税额','erp:accounting:invoice',2,5,7200,'invoices','accounting/Cash','acceptance'),
 (7206,'凭证管理','erp:accounting:voucher',2,6,7200,'vouchers','accounting/Ledger','acceptance'),
 (7207,'总账与明细','erp:accounting:ledger',2,7,7200,'ledger','accounting/Ledger','acceptance'),
 (7208,'预算控制','erp:accounting:budget',2,8,7200,'budgets','accounting/Budgets','acceptance'),
 (7209,'固定资产','erp:accounting:asset',2,9,7200,'assets','accounting/Assets','acceptance'),
 (7210,'期末结账','erp:accounting:period',2,10,7200,'periods','accounting/Ledger','acceptance'),
 (7211,'财务报表','erp:accounting:statements',2,11,7200,'statements','accounting/Ledger','acceptance');
INSERT IGNORE INTO sys_menu(id,name,permission,type,parent_id,visible,creator) VALUES
 (7221,'启用账套与维护科目','erp:accounting:configure',3,7201,1,'acceptance'),
 (7222,'成本计价及同步制证','erp:accounting:sync',3,7202,1,'acceptance'),
 (7223,'资金登记与核对','erp:accounting:pay',3,7203,1,'acceptance'),
 (7224,'登记与红冲发票','erp:accounting:bill',3,7205,1,'acceptance'),
 (7225,'手工制证','erp:accounting:prepare',3,7206,1,'acceptance'),
 (7226,'复核凭证','erp:accounting:review',3,7206,1,'acceptance'),
 (7227,'过账与冲销','erp:accounting:post',3,7206,1,'acceptance'),
 (7228,'预算编制与执行','erp:accounting:control',3,7208,1,'acceptance'),
 (7229,'资产操作与折旧','erp:accounting:maintain',3,7209,1,'acceptance'),
 (7230,'损益结转与结账','erp:accounting:close',3,7210,1,'acceptance');
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.id FROM sys_role r JOIN sys_menu m ON m.id BETWEEN 7200 AND 7230
WHERE r.role_key IN ('admin','finance_lead')
 OR (r.role_key='manager' AND m.id BETWEEN 7200 AND 7211)
 OR (r.role_key='cashier' AND m.id IN (7200,7203,7204,7223))
 OR (r.role_key='accountant' AND m.id NOT IN (7221,7223,7226,7230))
 OR (r.role_key='finance' AND m.id NOT IN (7221,7226,7230));
