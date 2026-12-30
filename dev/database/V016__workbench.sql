-- Prior installations can already have custom roles above the bootstrap range.
INSERT INTO sys_role(role_name,role_key,data_scope,create_by) VALUES
 ('财务人员','finance','3','acceptance'),
 ('经营管理者','manager','1','acceptance'),
 ('商城运营','mallops','3','acceptance');

-- Read access only. The trade and mall migrations assign their own operations.
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT role_id,id FROM sys_role CROSS JOIN sys_menu
WHERE role_key='manager' AND id IN (100,101,102,103,104,105,500,501);
CREATE INDEX ix_transfer_owner_state ON erp_transfer_plan(owner_id,state,created_at,id);
ALTER TABLE erp_transfer_plan ADD COLUMN review_state VARCHAR(12), ADD COLUMN review_comment VARCHAR(500);
