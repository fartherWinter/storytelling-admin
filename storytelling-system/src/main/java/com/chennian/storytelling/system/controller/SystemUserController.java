package com.chennian.storytelling.system.controller;

import com.chennian.storytelling.common.annotation.EventTrack;
import com.chennian.storytelling.common.enums.BusinessType;
import com.chennian.storytelling.common.enums.ModelType;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.TreeSelect;
import com.chennian.storytelling.bean.bo.SysUserSearchBo;
import com.chennian.storytelling.bean.model.SysDept;
import com.chennian.storytelling.bean.model.SysPost;
import com.chennian.storytelling.bean.model.SysRole;
import com.chennian.storytelling.bean.model.SysUser;
import com.chennian.storytelling.common.enums.ResultCode;
import com.chennian.storytelling.common.exception.StorytellingBindException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.common.utils.PageParam;
import com.chennian.storytelling.service.SysDeptService;
import com.chennian.storytelling.service.SysPostService;
import com.chennian.storytelling.service.SysRoleService;
import com.chennian.storytelling.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang.ArrayUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Random;

/**
 * 系统用户管理控制器
 * 提供用户的增删改查、状态管理、密码重置等功能
 * 
 * @author chennian
 * @date 2024/12/19
 */
@RestController
@RequestMapping("/system/user")
@Tag(name = "系统用户管理")
public class SystemUserController {

    private final SysUserService sysUserService;
    private final SysRoleService sysRoleService;
    private final SysDeptService sysDeptService;
    private final SysPostService sysPostService;
    
    public SystemUserController(SysUserService sysUserService, 
                               SysRoleService sysRoleService, 
                               SysDeptService sysDeptService, 
                               SysPostService sysPostService) {
        this.sysUserService = sysUserService;
        this.sysRoleService = sysRoleService;
        this.sysDeptService = sysDeptService;
        this.sysPostService = sysPostService;
    }

    /**
     * 分页查询用户列表
     */
    @PostMapping("/page")
    @Operation(summary = "用户列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "用户列表")
    public ServerResponseEntity<IPage<SysUser>> page(SysUserSearchBo sysUserSearchBo, PageParam<SysUser> page) {
        IPage<SysUser> userPage = sysUserService.findByPage(page, sysUserSearchBo);
        return ServerResponseEntity.success(userPage);
    }

    /**
     * 获取用户详细信息
     */
    @PostMapping("/info/{userId}")
    @Operation(summary = "用户详情")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "用户详情")
    public ServerResponseEntity<SysUser> info(@PathVariable("userId") Long userId) {
        SysUser user = sysUserService.getById(userId);
        return ServerResponseEntity.success(user);
    }

    /**
     * 新增用户
     */
    @PostMapping("/add")
    @Operation(summary = "新增用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.INSERT, description = "新增用户")
    public ServerResponseEntity<Integer> add(@Validated @RequestBody SysUser sysUser) {
        if (!sysUserService.checkUserNameUnique(sysUser)) {
            return ServerResponseEntity.showFailMsg("新增用户'" + sysUser.getUserName() + "'失败，登录账号已存在");
        } else if (!sysUserService.checkPhoneUnique(sysUser)) {
            return ServerResponseEntity.showFailMsg("新增用户'" + sysUser.getUserName() + "'失败，手机号码已存在");
        } else if (!sysUserService.checkEmailUnique(sysUser)) {
            return ServerResponseEntity.showFailMsg("新增用户'" + sysUser.getUserName() + "'失败，邮箱账号已存在");
        }
        
        // 设置默认密码
        if (sysUser.getPassword() == null || sysUser.getPassword().isEmpty()) {
            sysUser.setPassword("123456"); // 默认密码，实际应用中应该生成随机密码
        }
        
        sysUser.setSalt(java.util.UUID.randomUUID().toString());
        sysUser.setPassword(SecurityUtils.secureMd5(sysUser.getPassword() + sysUser.getSalt()));
        sysUser.setCreateBy(SecurityUtils.getUserName());
        int result = sysUserService.insertUser(sysUser);
        return ServerResponseEntity.success(result);
    }

    /**
     * 修改用户
     */
    @PostMapping("/update")
    @Operation(summary = "修改用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "修改用户")
    public ServerResponseEntity<Integer> update(@RequestBody SysUser user) {
        if (!sysUserService.checkUserNameUnique(user)) {
            return ServerResponseEntity.showFailMsg("修改用户'" + user.getUserName() + "'失败，登录账号已存在");
        } else if (!sysUserService.checkPhoneUnique(user)) {
            return ServerResponseEntity.showFailMsg("修改用户'" + user.getUserName() + "'失败，手机号码已存在");
        } else if (!sysUserService.checkEmailUnique(user)) {
            return ServerResponseEntity.showFailMsg("修改用户'" + user.getUserName() + "'失败，邮箱账号已存在");
        }
        
        user.setUpdateBy(SecurityUtils.getUserName());
        int result = sysUserService.updateUser(user);
        return ServerResponseEntity.success(result);
    }

    /**
     * 删除用户
     */
    @PostMapping("/remove/{userIds}")
    @Operation(summary = "删除用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.DELETE, description = "删除用户")
    public ServerResponseEntity<Integer> remove(@PathVariable("userIds") Long[] userIds) {
        if (ArrayUtils.contains(userIds, SecurityUtils.getUserId())) {
            return ServerResponseEntity.showFailMsg("当前用户不能删除");
        }
        int result = sysUserService.deleteUserByIds(userIds);
        return ServerResponseEntity.success(result);
    }

    /**
     * 重置用户密码
     */
    @PostMapping("/resetPwd")
    @Operation(summary = "重置用户密码")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "重置用户密码")
    public ServerResponseEntity<Integer> resetPwd(@RequestParam String userName, @RequestParam String password) {
        int result = sysUserService.resetUserPwd(userName, password);
        return ServerResponseEntity.success(result);
    }

    /**
     * 状态修改
     */
    @PostMapping("/changeStatus")
    @Operation(summary = "用户状态修改")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "用户状态修改")
    public ServerResponseEntity<Integer> changeStatus(@RequestBody SysUser sysUser) {
        if (sysUser.getUserId().equals(SecurityUtils.getUserId())) {
            return ServerResponseEntity.showFailMsg("不允许修改当前用户状态");
        }
        sysUser.setUpdateBy(SecurityUtils.getUserName());
        int result = sysUserService.updateUserStatus(sysUser);
        return ServerResponseEntity.success(result);
    }

    /**
     * 导出用户数据
     */
    @PostMapping("/export")
    @Operation(summary = "导出用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.EXPORT, description = "导出用户")
    public ServerResponseEntity<Void> export(HttpServletResponse response, SysUser user) {
        // TODO: 实现用户数据导出功能
        return ServerResponseEntity.success();
    }

    /**
     * 获取部门树选择器
     */
    @PostMapping("/deptTree")
    @Operation(summary = "获取部门树")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "获取部门树")
    public ServerResponseEntity<List<TreeSelect>> deptTree(SysDept sysDept) {
        List<SysDept> depts = sysDeptService.selectDeptList(sysDept);
        List<TreeSelect> treeSelects = sysDeptService.buildDeptTreeSelect(depts);
        return ServerResponseEntity.success(treeSelects);
    }

    /**
     * 获取岗位选择器
     */
    @PostMapping("/postTree")
    @Operation(summary = "获取岗位下拉")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "获取岗位下拉")
    public ServerResponseEntity<List<SysPost>> postTree(SysPost sysPost) {
        List<SysPost> posts = sysPostService.selectPostList(sysPost);
        return ServerResponseEntity.success(posts);
    }

    /**
     * 获取角色选择器
     */
    @PostMapping("/roleTree")
    @Operation(summary = "获取角色下拉")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "获取角色下拉")
    public ServerResponseEntity<List<SysRole>> roleTree(SysRole sysRole) {
        List<SysRole> roles = sysRoleService.selectRoleList(sysRole);
        return ServerResponseEntity.success(roles);
    }
}
