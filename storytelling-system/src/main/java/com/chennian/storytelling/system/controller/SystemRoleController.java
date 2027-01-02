package com.chennian.storytelling.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.storytelling.common.annotation.EventTrack;
import com.chennian.storytelling.common.enums.BusinessType;
import com.chennian.storytelling.common.enums.ModelType;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.model.SysRole;
import com.chennian.storytelling.bean.model.SysRoleMenu;
import com.chennian.storytelling.bean.model.SysUserRole;
import com.chennian.storytelling.common.enums.ResultCode;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.common.utils.PageParam;
import com.chennian.storytelling.service.SysRoleService;
import com.chennian.storytelling.service.SysRoleMenuService;
import com.chennian.storytelling.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 系统角色管理控制器
 * 提供角色的增删改查、权限分配等功能
 * 
 * @author chennian
 * @date 2024/12/19
 */
@RestController
@RequestMapping("/system/role")
@Tag(name = "系统角色管理")
public class SystemRoleController {

    private final SysRoleService sysRoleService;
    private final SysRoleMenuService sysRoleMenuService;
    private final SysUserService sysUserService;
    
    public SystemRoleController(SysRoleService sysRoleService, 
                               SysRoleMenuService sysRoleMenuService,
                               SysUserService sysUserService) {
        this.sysRoleService = sysRoleService;
        this.sysRoleMenuService = sysRoleMenuService;
        this.sysUserService = sysUserService;
    }

    /**
     * 分页查询角色列表
     */
    @PostMapping("/page")
    @SaCheckPermission("system:role:list")
    @Operation(summary = "角色列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "角色列表")
    public ServerResponseEntity<IPage<SysRole>> page(SysRole sysRole, PageParam<SysRole> page) {
        IPage<SysRole> rolePage = sysRoleService.page(page, new QueryWrapper<SysRole>().eq("del_flag", "0")
                .like(sysRole.getRoleName() != null, "role_name", sysRole.getRoleName())
                .like(sysRole.getRoleKey() != null, "role_key", sysRole.getRoleKey())
                .eq(org.springframework.util.StringUtils.hasText(sysRole.getStatus()), "status", sysRole.getStatus()).orderByAsc("role_sort"));
        return ServerResponseEntity.success(rolePage);
    }

    /**
     * 获取角色详细信息
     */
    @PostMapping("/info/{roleId}")
    @SaCheckPermission("system:role:query")
    @Operation(summary = "角色详情")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "角色详情")
    public ServerResponseEntity<SysRole> info(@PathVariable("roleId") Long roleId) {
        SysRole role = sysRoleService.getById(roleId);
        return ServerResponseEntity.success(role);
    }

    /**
     * 新增角色
     */
    @PostMapping("/add")
    @SaCheckPermission("system:role:add")
    @Operation(summary = "新增角色")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.INSERT, description = "新增角色")
    public ServerResponseEntity<Integer> add(@Validated @RequestBody SysRole sysRole) {
        if (!sysRoleService.checkRoleNameUnique(sysRole)) {
            return ServerResponseEntity.showFailMsg("新增角色'" + sysRole.getRoleName() + "'失败，角色名称已存在");
        } else if (!sysRoleService.checkRoleKeyUnique(sysRole)) {
            return ServerResponseEntity.showFailMsg("新增角色'" + sysRole.getRoleName() + "'失败，角色权限已存在");
        }
        
        sysRole.setCreateBy(SecurityUtils.getUserName());
        int result = sysRoleService.insertRole(sysRole);
        return ServerResponseEntity.success(result);
    }

    /**
     * 修改角色
     */
    @PostMapping("/update")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "修改角色")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "修改角色")
    public ServerResponseEntity<Integer> update(@RequestBody SysRole sysRole) {
        if (!sysRoleService.checkRoleNameUnique(sysRole)) {
            return ServerResponseEntity.showFailMsg("修改角色'" + sysRole.getRoleName() + "'失败，角色名称已存在");
        } else if (!sysRoleService.checkRoleKeyUnique(sysRole)) {
            return ServerResponseEntity.showFailMsg("修改角色'" + sysRole.getRoleName() + "'失败，角色权限已存在");
        }
        
        sysRole.setUpdateBy(SecurityUtils.getUserName());
        int result = sysRoleService.updateRole(sysRole);
        return ServerResponseEntity.success(result);
    }

    /**
     * 删除角色
     */
    @PostMapping("/remove/{roleIds}")
    @SaCheckPermission("system:role:remove")
    @Operation(summary = "删除角色")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.DELETE, description = "删除角色")
    public ServerResponseEntity<Integer> remove(@PathVariable("roleIds") Long[] roleIds) {
        int result = sysRoleService.deleteRoleByIds(roleIds);
        return ServerResponseEntity.success(result);
    }

    /**
     * 状态修改
     */
    @PostMapping("/changeStatus")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "角色状态修改")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "角色状态修改")
    public ServerResponseEntity<Integer> changeStatus(@RequestBody SysRole sysRole) {
        sysRole.setUpdateBy(SecurityUtils.getUserName());
        int result = sysRoleService.updateRoleStatus(sysRole);
        return ServerResponseEntity.success(result);
    }

    /**
     * 获取角色选择框列表
     */
    @PostMapping("/optionselect")
    @SaCheckPermission("system:role:list")
    @Operation(summary = "角色选择框列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "角色选择框列表")
    public ServerResponseEntity<List<SysRole>> optionselect() {
        List<SysRole> roles = sysRoleService.selectRoleAll();
        return ServerResponseEntity.success(roles);
    }

    /**
     * 查询已分配用户角色列表
     */
    @PostMapping("/authUser/allocatedList")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "查询已分配用户角色列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "查询已分配用户角色列表")
    public ServerResponseEntity<IPage<com.chennian.storytelling.bean.model.SysUser>> allocatedList(SysRole sysRole,
                                                                                                    @RequestParam(required = false) String userName,
                                                                                                    @RequestParam(required = false) String phoneNumber,
                                                                                                    PageParam<com.chennian.storytelling.bean.model.SysUser> page) {
        if (sysRole.getRoleId() == null) {
            return ServerResponseEntity.showFailMsg("角色ID不能为空");
        }
        com.chennian.storytelling.bean.model.SysUser filter = new com.chennian.storytelling.bean.model.SysUser();
        filter.setRoleId(sysRole.getRoleId());
        filter.setUserName(userName);
        filter.setPhoneNumber(phoneNumber);
        return ServerResponseEntity.success(sysUserService.selectAllocatedPage(page, filter));
    }

    /**
     * 查询未分配用户角色列表
     */
    @PostMapping("/authUser/unallocatedList")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "查询未分配用户角色列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "查询未分配用户角色列表")
    public ServerResponseEntity<IPage<com.chennian.storytelling.bean.model.SysUser>> unallocatedList(SysRole sysRole,
                                                                                                      @RequestParam(required = false) String userName,
                                                                                                      @RequestParam(required = false) String phoneNumber,
                                                                                                      PageParam<com.chennian.storytelling.bean.model.SysUser> page) {
        if (sysRole.getRoleId() == null) {
            return ServerResponseEntity.showFailMsg("角色ID不能为空");
        }
        com.chennian.storytelling.bean.model.SysUser filter = new com.chennian.storytelling.bean.model.SysUser();
        filter.setRoleId(sysRole.getRoleId());
        filter.setUserName(userName);
        filter.setPhoneNumber(phoneNumber);
        return ServerResponseEntity.success(sysUserService.selectUnallocatedPage(page, filter));
    }

    /**
     * 取消授权用户
     */
    @PostMapping("/authUser/cancel")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "取消授权用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.GRANT, description = "取消授权用户")
    public ServerResponseEntity<Integer> cancelAuthUser(@RequestParam Long roleId, @RequestParam Long userId) {
        SysUserRole userRole = new SysUserRole();
        userRole.setRoleId(roleId);
        userRole.setUserId(userId);
        int result = sysRoleService.deleteAuthUser(userRole);
        return ServerResponseEntity.success(result);
    }

    /**
     * 批量取消授权用户
     */
    @PostMapping("/authUser/cancelAll")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "批量取消授权用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.GRANT, description = "批量取消授权用户")
    public ServerResponseEntity<Integer> cancelAuthUserAll(@RequestParam Long roleId, @RequestParam Long[] userIds) {
        int result = sysRoleService.deleteAuthUsers(roleId, userIds);
        return ServerResponseEntity.success(result);
    }

    /**
     * 批量选择用户授权
     */
    @PostMapping("/authUser/selectAll")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "批量选择用户授权")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.GRANT, description = "批量选择用户授权")
    public ServerResponseEntity<Integer> selectAuthUserAll(@RequestParam Long roleId, @RequestParam Long[] userIds) {
        int result = sysRoleService.insertAuthUsers(roleId, userIds);
        return ServerResponseEntity.success(result);
    }

    /**
     * 获取角色菜单权限
     */
    @PostMapping("/menuTreeselect/{roleId}")
    @SaCheckPermission("system:role:list")
    @Operation(summary = "获取角色菜单权限")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "获取角色菜单权限")
    public ServerResponseEntity<List<Long>> roleMenuTreeselect(@PathVariable("roleId") Long roleId) {
        List<Long> menuIds = sysRoleMenuService.list(new QueryWrapper<SysRoleMenu>().eq("role_id", roleId))
                .stream().map(SysRoleMenu::getMenuId).toList();
        return ServerResponseEntity.success(menuIds);
    }

    /**
     * 修改保存角色权限
     */
    @PostMapping("/authDataScope")
    @SaCheckPermission("system:role:edit")
    @Operation(summary = "修改保存角色权限")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "修改保存角色权限")
    public ServerResponseEntity<Integer> authDataScope(@RequestBody SysRole role) {
        role.setUpdateBy(SecurityUtils.getUserName());
        int result = sysRoleService.authDataScope(role);
        return ServerResponseEntity.success(result);
    }
}
