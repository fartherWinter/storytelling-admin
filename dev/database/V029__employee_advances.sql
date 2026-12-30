INSERT IGNORE INTO erp_fin_account(code,name,category,auxiliary) VALUES ('1221','其他应收款·员工借款','ASSET','NONE');
CREATE TABLE IF NOT EXISTS erp_ops_advance (
 id CHAR(36) PRIMARY KEY, employee_id CHAR(36) NOT NULL, amount DECIMAL(16,2) NOT NULL,
 note VARCHAR(200) NOT NULL, state VARCHAR(16) NOT NULL DEFAULT 'PENDING', owner_id BIGINT NOT NULL,
 reviewer_id BIGINT, comment VARCHAR(200), paid_by BIGINT, payment_voucher VARCHAR(120),
 charge_id CHAR(36) UNIQUE, paid_at DATETIME(3), booked BOOLEAN NOT NULL DEFAULT FALSE,
 created_at DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), FOREIGN KEY(employee_id) REFERENCES erp_ops_employee(id),
 FOREIGN KEY(charge_id) REFERENCES erp_ops_charge(id), CHECK(amount>0),
 CHECK(state IN ('PENDING','APPROVED','REJECTED','PAID','LINKED','SETTLED')), INDEX(employee_id,state)
) ENGINE=InnoDB;
