-- The approved time sheet is an accrual, not a payment.
INSERT IGNORE INTO erp_fin_account(code,name,category,auxiliary)
VALUES ('2211','应付职工薪酬','LIABILITY','NONE');
