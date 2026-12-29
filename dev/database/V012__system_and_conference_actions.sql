-- A parent navigation node grants read access only. Creating or closing a room
-- requires a separate action permission even after the role tree is edited.
UPDATE sys_menu SET name='会议大厅', permission='conference:room:view'
WHERE id=301 AND creator='acceptance';
UPDATE sys_menu SET name='创建会议', permission='conference:room:create'
WHERE id=3011 AND creator='acceptance';
DELETE FROM sys_role_menu WHERE role_id=11 AND menu_id=3011;
INSERT IGNORE INTO sys_role_menu(role_id,menu_id) VALUES (11,300),(11,301),(11,3012);

INSERT INTO sys_menu(id,name,permission,type,parent_id,visible,creator) VALUES
(2011,'用户详情','system:user:query',3,201,1,'acceptance'),
(2012,'新增用户','system:user:add',3,201,1,'acceptance'),
(2013,'编辑用户','system:user:edit',3,201,1,'acceptance'),
(2014,'重置密码','system:user:resetPwd',3,201,1,'acceptance'),
(2015,'删除用户','system:user:remove',3,201,1,'acceptance'),
(2021,'角色详情','system:role:query',3,202,1,'acceptance'),
(2022,'新增角色','system:role:add',3,202,1,'acceptance'),
(2023,'编辑角色','system:role:edit',3,202,1,'acceptance'),
(2024,'删除角色','system:role:remove',3,202,1,'acceptance'),
(2025,'菜单列表','system:menu:list',3,202,1,'acceptance'),
(2026,'部门列表','system:dept:list',3,202,1,'acceptance'),
(3013,'更新会议','conference:room:update',3,301,1,'acceptance'),
(3014,'关闭会议','conference:room:delete',3,301,1,'acceptance'),
(3015,'管理参会人','conference:room:manage',3,301,1,'acceptance')
ON DUPLICATE KEY UPDATE permission=VALUES(permission);
INSERT IGNORE INTO sys_role_menu(role_id,menu_id)
SELECT 1,id FROM sys_menu WHERE creator='acceptance';
