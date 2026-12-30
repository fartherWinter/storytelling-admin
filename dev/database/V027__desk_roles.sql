INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
 SELECT role_id,id FROM sys_role CROSS JOIN sys_menu WHERE id IN (7920,7921) AND role_key IN
 ('sales_rep','purchaser','cashier','accountant','finance_lead','personnel','planner','foreman','inspector','technician','projectlead');
UPDATE sys_menu SET component='warehouse/Picking' WHERE id=7904;
