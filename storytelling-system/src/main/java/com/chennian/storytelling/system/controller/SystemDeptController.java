package com.chennian.storytelling.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.chennian.storytelling.common.annotation.EventTrack;
import com.chennian.storytelling.common.enums.BusinessType;
import com.chennian.storytelling.common.enums.ModelType;

import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.TreeSelect;
import com.chennian.storytelling.bean.model.SysDept;
import com.chennian.storytelling.common.enums.ResultCode;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.service.SysDeptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.apache.commons.lang.ArrayUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 系统部门管理控制器
 * 提供部门的增删改查、树形结构管理等功能
 * 
 * @author chennian
 * @date 2024/12/19
 */
@RestController
@RequestMapping("/system/dept")
@Tag(name = "系统部门管理")
public class SystemDeptController {

    private final SysDeptService sysDeptService;
    
    public SystemDeptController(SysDeptService sysDeptService) {
        this.sysDeptService = sysDeptService;
    }

    /**
     * 获取部门列表
     */
    @PostMapping("/list")
    @SaCheckPermission("system:dept:list")
    @Operation(summary = "部门列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "部门列表")
    public ServerResponseEntity<List<SysDept>> list(SysDept sysDept) {
        List<SysDept> depts = sysDeptService.selectDeptList(sysDept);
        return ServerResponseEntity.success(depts);
    }

    /**
     * 查询部门列表（排除节点）
     */
    @PostMapping("/list/exclude/{deptId}")
    @SaCheckPermission("system:dept:list")
    @Operation(summary = "查询部门列表（排除节点）")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "查询部门列表（排除节点）")
    public ServerResponseEntity<List<SysDept>> excludeChild(@PathVariable(value = "deptId", required = false) Long deptId) {
        List<SysDept> depts = sysDeptService.selectDeptList(new SysDept());
        depts.removeIf(d -> d.getDeptId().intValue() == deptId || ArrayUtils.contains(d.getAncestors().split(","), deptId + ""));
        return ServerResponseEntity.success(depts);
    }

    /**
     * 根据部门编号获取详细信息
     */
    @PostMapping("/info/{deptId}")
    @SaCheckPermission("system:dept:query")
    @Operation(summary = "部门详情")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "部门详情")
    public ServerResponseEntity<SysDept> info(@PathVariable Long deptId) {
        SysDept dept = sysDeptService.selectDeptById(deptId);
        return ServerResponseEntity.success(dept);
    }

    /**
     * 获取部门下拉树列表
     */
    @PostMapping("/treeselect")
    @SaCheckPermission("system:dept:list")
    @Operation(summary = "部门下拉树列表")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "部门下拉树列表")
    public ServerResponseEntity<List<TreeSelect>> treeselect(SysDept sysDept) {
        List<SysDept> depts = sysDeptService.selectDeptList(sysDept);
        List<TreeSelect> treeSelects = sysDeptService.buildDeptTreeSelect(depts);
        return ServerResponseEntity.success(treeSelects);
    }

    /**
     * 加载对应角色部门列表树
     */
    @PostMapping("/roleDeptTreeselect/{roleId}")
    @SaCheckPermission("system:dept:list")
    @Operation(summary = "加载对应角色部门列表树")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.SEARCH, description = "加载对应角色部门列表树")
    public ServerResponseEntity<Object> roleDeptTreeselect(@PathVariable("roleId") Long roleId) {
        List<SysDept> depts = sysDeptService.selectDeptList(new SysDept());
        List<TreeSelect> treeSelects = sysDeptService.buildDeptTreeSelect(depts);
        List<Long> checkedKeys = sysDeptService.selectDeptListByRoleId(roleId);
        
        return ServerResponseEntity.success(new Object() {
            public List<TreeSelect> getDepts() { return treeSelects; }
            public List<Long> getCheckedKeys() { return checkedKeys; }
        });
    }

    /**
     * 新增部门
     */
    @PostMapping("/add")
    @SaCheckPermission("system:dept:add")
    @Operation(summary = "新增部门")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.INSERT, description = "新增部门")
    public ServerResponseEntity<Integer> add(@Validated @RequestBody SysDept sysDept) {
        if (!sysDeptService.checkDeptNameUnique(sysDept)) {
            return ServerResponseEntity.showFailMsg("新增部门'" + sysDept.getDeptName() + "'失败，部门名称已存在");
        }
        
        sysDept.setCreateBy(SecurityUtils.getUserName());
        int result = sysDeptService.insertDept(sysDept);
        return ServerResponseEntity.success(result);
    }

    /**
     * 修改部门
     */
    @PostMapping("/update")
    @SaCheckPermission("system:dept:edit")
    @Operation(summary = "修改部门")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "修改部门")
    public ServerResponseEntity<Integer> update(@RequestBody SysDept sysDept) {
        Long deptId = sysDept.getDeptId();
        if (!sysDeptService.checkDeptNameUnique(sysDept)) {
            return ServerResponseEntity.showFailMsg("修改部门'" + sysDept.getDeptName() + "'失败，部门名称已存在");
        } else if (sysDept.getParentId().equals(deptId)) {
            return ServerResponseEntity.showFailMsg("修改部门'" + sysDept.getDeptName() + "'失败，上级部门不能是自己");
        } else if (sysDeptService.hasChildByDeptId(deptId) && "1".equals(sysDept.getStatus())) {
            return ServerResponseEntity.showFailMsg("该部门包含未停用的子部门！");
        }
        
        sysDept.setUpdateBy(SecurityUtils.getUserName());
        int result = sysDeptService.updateDept(sysDept);
        return ServerResponseEntity.success(result);
    }

    /**
     * 删除部门
     */
    @PostMapping("/remove/{deptId}")
    @SaCheckPermission("system:dept:remove")
    @Operation(summary = "删除部门")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.DELETE, description = "删除部门")
    public ServerResponseEntity<Integer> remove(@PathVariable Long deptId) {
        if (sysDeptService.hasChildByDeptId(deptId)) {
            return ServerResponseEntity.showFailMsg("存在下级部门,不允许删除");
        }
        if (sysDeptService.checkDeptExistUser(deptId)) {
            return ServerResponseEntity.showFailMsg("部门存在用户,不允许删除");
        }
        
        int result = sysDeptService.deleteDeptById(deptId);
        return ServerResponseEntity.success(result);
    }

    /**
     * 状态修改
     */
    @PostMapping("/changeStatus")
    @SaCheckPermission("system:dept:edit")
    @Operation(summary = "部门状态修改")
    @EventTrack(title = ModelType.SYSTEM, businessType = BusinessType.UPDATE, description = "部门状态修改")
    public ServerResponseEntity<Integer> changeStatus(@RequestBody SysDept sysDept) {
        sysDept.setUpdateBy(SecurityUtils.getUserName());
        int result = sysDeptService.changeStatus(sysDept);
        return ServerResponseEntity.success(result);
    }
}
