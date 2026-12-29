-- Dedicated acceptance catalog. Roles and menu grants are stable across runs.
INSERT INTO sys_role(role_id,role_name,role_key,data_scope,create_by) VALUES
(11,'业务员','operator','3','acceptance'),(12,'库管员','keeper','3','acceptance'),
(13,'审批员','approver','5','acceptance'),(14,'报表查看员','reader','5','acceptance')
ON DUPLICATE KEY UPDATE role_key=VALUES(role_key);

UPDATE sys_menu SET name='客户管理' WHERE id=101 AND creator='dev-bootstrap';
INSERT INTO sys_menu(id,name,permission,type,sort,parent_id,path,component,creator) VALUES
(102,'商品管理','erp:product:list',2,2,100,'product','erp/ProductManagement','acceptance'),
(103,'供应商管理','erp:supplier:list',2,3,100,'supplier','erp/SupplierManagement','acceptance'),
(104,'库存管理','erp:inventory:list',2,4,100,'inventory','erp/InventoryManagement','acceptance'),
(200,'系统管理',NULL,1,2,0,'/system','Layout','acceptance'),
(201,'用户管理','system:user:list',2,1,200,'users','system/UserManagement','acceptance'),
(202,'角色管理','system:role:list',2,2,200,'roles','system/RoleManagement','acceptance'),
(300,'会议',NULL,1,3,0,'/conference','Layout','acceptance'),
(301,'创建会议','conference:room:create',2,1,300,'create','conference/CreateConference','acceptance'),
(400,'工作流',NULL,1,4,0,'/workflow','Layout','acceptance'),
(401,'流程审批','workflow:approval:use',2,1,400,'admin','workflow/AdminWorkflow','acceptance'),
(500,'报表',NULL,1,5,0,'/report','Layout','acceptance'),
(501,'报表中心','report:center:view',2,1,500,'center','report/ReportCenter','acceptance')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);

INSERT INTO sys_menu(id,name,permission,type,parent_id,visible,creator) VALUES
(1011,'新增客户','erp:customer:add',3,101,1,'acceptance'),
(1012,'编辑客户','erp:customer:edit',3,101,1,'acceptance'),
(1013,'删除客户','erp:customer:remove',3,101,1,'acceptance'),
(1021,'新增商品','erp:product:add',3,102,1,'acceptance'),
(1022,'编辑商品','erp:product:edit',3,102,1,'acceptance'),
(1023,'删除商品','erp:product:remove',3,102,1,'acceptance'),
(1031,'新增供应商','erp:supplier:add',3,103,1,'acceptance'),
(1032,'编辑供应商','erp:supplier:edit',3,103,1,'acceptance'),
(1033,'删除供应商','erp:supplier:remove',3,103,1,'acceptance'),
(1041,'调整库存','erp:inventory:adjust',3,104,1,'acceptance'),
(1042,'盘点','erp:inventory:stocktake',3,104,1,'acceptance'),
(1043,'调拨','erp:inventory:transfer',3,104,1,'acceptance'),
(3011,'查看会议','conference:room:view',3,301,1,'acceptance'),
(3012,'加入会议','conference:room:join',3,301,1,'acceptance')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);

INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT 1,id FROM sys_menu WHERE creator='acceptance' UNION ALL
SELECT 11,id FROM sys_menu WHERE id IN (100,101,102,103,3011,3012) OR parent_id IN (101,102,103) UNION ALL
SELECT 12,id FROM sys_menu WHERE id IN (100,102,104) OR parent_id=104 UNION ALL
SELECT 13,id FROM sys_menu WHERE id IN (400,401) UNION ALL
SELECT 14,id FROM sys_menu WHERE id IN (500,501);
