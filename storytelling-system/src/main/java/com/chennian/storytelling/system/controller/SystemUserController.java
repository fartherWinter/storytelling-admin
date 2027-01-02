package com.chennian.storytelling.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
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
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.io.IOException;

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
    @SaCheckPermission("system:user:list")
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
    @SaCheckPermission("system:user:query")
    @Operation(summary = "用户详情")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "用户详情")
    public ServerResponseEntity<SysUser> info(@PathVariable("userId") Long userId) {
        sysUserService.checkUserDataScope(userId);
        SysUser user = sysUserService.selectUserById(userId);
        return ServerResponseEntity.success(user);
    }

    /**
     * 新增用户
     */
    @PostMapping("/add")
    @SaCheckPermission("system:user:add")
    @Operation(summary = "新增用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.INSERT, description = "新增用户")
    public ServerResponseEntity<Integer> add(@Validated @RequestBody SysUser sysUser) {
        if (!sysUserService.checkUserNameUnique(sysUser)) {
            return ServerResponseEntity.showFailMsg("登录账号已存在");
        }
        sysUser.setCreateBy(SecurityUtils.getUserName());
        return ServerResponseEntity.success(sysUserService.insertUser(sysUser));
    }

    /**
     * 修改用户
     */
    @PostMapping("/update")
    @SaCheckPermission("system:user:edit")
    @Operation(summary = "修改用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "修改用户")
    public ServerResponseEntity<Integer> update(@RequestBody SysUser user) {
        if (user.getUserName() != null && !sysUserService.checkUserNameUnique(user)) {
            return ServerResponseEntity.showFailMsg("登录账号已存在");
        }
        user.setUpdateBy(SecurityUtils.getUserName());
        return ServerResponseEntity.success(sysUserService.updateUser(user));
    }

    /**
     * 删除用户
     */
    @PostMapping("/remove/{userIds}")
    @SaCheckPermission("system:user:remove")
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
    @SaCheckPermission("system:user:resetPwd")
    @Operation(summary = "重置用户密码")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "重置用户密码")
    public ServerResponseEntity<Integer> resetPwd(@RequestParam String userName,
            @RequestParam(required = false) String password, @RequestParam(required = false) String passWord) {
        return ServerResponseEntity.success(sysUserService.resetUserPwd(userName, password != null ? password : passWord));
    }

    /**
     * 状态修改
     */
    @PostMapping("/changeStatus")
    @SaCheckPermission("system:user:edit")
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
    @SaCheckPermission("system:user:list")
    @Operation(summary = "导出用户")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.EXPORT, description = "导出用户")
    public ServerResponseEntity<Void> export(HttpServletResponse response, SysUser user) {
        List<SysUser> users = sysUserService.selectUserList(user);
        StringBuilder csv = new StringBuilder("\uFEFF")
                .append("用户ID,登录账号,用户昵称,部门,邮箱,手机号码,状态,创建时间\r\n");
        for (SysUser item : users) {
            csv.append(csvCell(item.getUserId()))
                    .append(',').append(csvCell(item.getUserName()))
                    .append(',').append(csvCell(item.getNickName()))
                    .append(',').append(csvCell(item.getDeptName()))
                    .append(',').append(csvCell(item.getEmail()))
                    .append(',').append(csvCell(item.getPhoneNumber()))
                    .append(',').append(csvCell(item.getStatus()))
                    .append(',').append(csvCell(item.getCreateTime()))
                    .append("\r\n");
        }
        try {
            response.reset();
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("text/csv;charset=UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                    + URLEncoder.encode("用户数据.csv", StandardCharsets.UTF_8));
            response.getOutputStream().write(csv.toString().getBytes(StandardCharsets.UTF_8));
            response.flushBuffer();
            return null;
        } catch (IOException ex) {
            throw new IllegalStateException("用户数据导出失败", ex);
        }
    }

    private String csvCell(Object value) {
        String text = value == null ? "" : String.valueOf(value);
        String leading = text.stripLeading();
        if (!leading.isEmpty() && "=+@-".indexOf(leading.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + "\"";
    }

    /**
     * 获取部门树选择器
     */
    @PostMapping("/deptTree")
    @SaCheckPermission("system:user:list")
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
    @SaCheckPermission("system:user:list")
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
    @SaCheckPermission("system:user:list")
    @Operation(summary = "获取角色下拉")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "获取角色下拉")
    public ServerResponseEntity<List<SysRole>> roleTree(SysRole sysRole) {
        List<SysRole> roles = sysRoleService.selectRoleList(sysRole);
        return ServerResponseEntity.success(roles);
    }
}
