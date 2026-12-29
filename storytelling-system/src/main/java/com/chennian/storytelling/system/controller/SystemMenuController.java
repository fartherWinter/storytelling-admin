package com.chennian.storytelling.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.storytelling.common.annotation.EventTrack;
import com.chennian.storytelling.common.enums.BusinessType;
import com.chennian.storytelling.common.enums.ModelType;

import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.TreeSelect;
import com.chennian.storytelling.bean.model.SysMenu;
import com.chennian.storytelling.bean.vo.RouterVo;
import com.chennian.storytelling.common.enums.ResultCode;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.service.SysMenuService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 系统菜单管理控制器
 * 提供菜单的增删改查、权限管理等功能
 * 
 * @author chennian
 * @date 2024/12/19
 */
@RestController
@RequestMapping("/system/menu")
@Tag(name = "系统菜单管理")
public class SystemMenuController {

    private final SysMenuService sysMenuService;
    
    public SystemMenuController(SysMenuService sysMenuService) {
        this.sysMenuService = sysMenuService;
    }

    /**
     * 获取菜单列表
     */
    @PostMapping("/list")
    @SaCheckPermission("system:menu:list")
    @Operation(summary = "菜单列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "菜单列表")
    public ServerResponseEntity<List<SysMenu>> list(SysMenu sysMenu) {
        List<SysMenu> menus = sysMenuService.selectMenuList(sysMenu, SecurityUtils.getUserId());
        return ServerResponseEntity.success(menus);
    }

    /**
     * 根据菜单编号获取详细信息
     */
    @PostMapping("/info/{menuId}")
    @SaCheckPermission("system:menu:query")
    @Operation(summary = "菜单详情")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "菜单详情")
    public ServerResponseEntity<SysMenu> info(@PathVariable Long menuId) {
        SysMenu menu = sysMenuService.selectMenuById(menuId);
        return ServerResponseEntity.success(menu);
    }

    /**
     * 获取菜单下拉树列表
     */
    @PostMapping("/treeselect")
    @SaCheckPermission("system:menu:list")
    @Operation(summary = "菜单下拉树列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "菜单下拉树列表")
    public ServerResponseEntity<List<TreeSelect>> treeselect(SysMenu sysMenu) {
        List<SysMenu> menus = sysMenuService.selectMenuList(sysMenu, SecurityUtils.getUserId());
        List<TreeSelect> treeSelects = sysMenuService.buildMenuTreeSelect(menus);
        return ServerResponseEntity.success(treeSelects);
    }

    /**
     * 加载对应角色菜单列表树
     */
    @PostMapping("/roleMenuTreeselect/{roleId}")
    @SaCheckPermission("system:menu:list")
    @Operation(summary = "加载对应角色菜单列表树")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "加载对应角色菜单列表树")
    public ServerResponseEntity<Object> roleMenuTreeselect(@PathVariable("roleId") Long roleId) {
        List<SysMenu> menus = sysMenuService.selectMenuList(SecurityUtils.getUserId());
        List<TreeSelect> treeSelects = sysMenuService.buildMenuTreeSelect(menus);
        List<Long> checkedKeys = sysMenuService.selectMenuListByRoleId(roleId);
        
        return ServerResponseEntity.success(new Object() {
            public List<TreeSelect> getMenus() { return treeSelects; }
            public List<Long> getCheckedKeys() { return checkedKeys; }
        });
    }

    /**
     * 新增菜单
     */
    @PostMapping("/add")
    @SaCheckPermission("system:menu:add")
    @Operation(summary = "新增菜单")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.INSERT, description = "新增菜单")
    public ServerResponseEntity<Integer> add(@Validated @RequestBody SysMenu sysMenu) {
        if (!sysMenuService.checkMenuNameUnique(sysMenu)) {
            return ServerResponseEntity.showFailMsg("新增菜单'" + sysMenu.getName() + "'失败，菜单名称已存在");
        } else if (pathExists(sysMenu)) {
            return ServerResponseEntity.showFailMsg("新增菜单'" + sysMenu.getName() + "'失败，路由地址已存在");
        }
        
        sysMenu.setCreator(SecurityUtils.getUserName());
        int result = sysMenuService.insertMenu(sysMenu);
        return ServerResponseEntity.success(result);
    }

    /**
     * 修改菜单
     */
    @PostMapping("/update")
    @SaCheckPermission("system:menu:edit")
    @Operation(summary = "修改菜单")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "修改菜单")
    public ServerResponseEntity<Integer> update(@RequestBody SysMenu sysMenu) {
        if (!sysMenuService.checkMenuNameUnique(sysMenu)) {
            return ServerResponseEntity.showFailMsg("修改菜单'" + sysMenu.getName() + "'失败，菜单名称已存在");
        } else if (pathExists(sysMenu)) {
            return ServerResponseEntity.showFailMsg("修改菜单'" + sysMenu.getName() + "'失败，路由地址已存在");
        } else if (sysMenu.getId().equals(sysMenu.getParentId())) {
            return ServerResponseEntity.showFailMsg("修改菜单'" + sysMenu.getName() + "'失败，上级菜单不能选择自己");
        }
        
        sysMenu.setUpdater(SecurityUtils.getUserName());
        int result = sysMenuService.updateMenu(sysMenu);
        return ServerResponseEntity.success(result);
    }

    /**
     * 删除菜单
     */
    @PostMapping("/remove/{menuId}")
    @SaCheckPermission("system:menu:remove")
    @Operation(summary = "删除菜单")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.DELETE, description = "删除菜单")
    public ServerResponseEntity<Integer> remove(@PathVariable("menuId") Long menuId) {
        if (sysMenuService.hasChildByMenuId(menuId)) {
            return ServerResponseEntity.showFailMsg("存在子菜单,不允许删除");
        }
        if (sysMenuService.checkMenuExistRole(menuId)) {
            return ServerResponseEntity.showFailMsg("菜单已分配,不允许删除");
        }
        
        int result = sysMenuService.deleteMenuById(menuId);
        return ServerResponseEntity.success(result);
    }

    /**
     * 获取路由信息
     */
    @PostMapping("/getRouters")
    @SaCheckPermission("system:menu:list")
    @Operation(summary = "获取路由信息")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "获取路由信息")
    public ServerResponseEntity<List<RouterVo>> getRouters() {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = sysMenuService.selectMenuTreeByUserId(userId);
        return ServerResponseEntity.success(sysMenuService.buildMenus(menus));
    }

    /**
     * 状态修改
     */
    @PostMapping("/changeStatus")
    @SaCheckPermission("system:menu:edit")
    @Operation(summary = "菜单状态修改")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "菜单状态修改")
    public ServerResponseEntity<Integer> changeStatus(@RequestBody SysMenu sysMenu) {
        sysMenu.setUpdater(SecurityUtils.getUserName());
        int result = sysMenuService.updateMenu(sysMenu);
        return ServerResponseEntity.success(result);
    }

    private boolean pathExists(SysMenu menu) {
        return menu.getPath() != null && !menu.getPath().isBlank()
                && sysMenuService.lambdaQuery().eq(SysMenu::getPath, menu.getPath())
                .ne(menu.getId() != null, SysMenu::getId, menu.getId()).count() > 0;
    }
}
