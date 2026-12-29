package com.chennian.storytelling.service.impl;

import cn.dev33.satoken.stp.StpInterface;
import com.chennian.storytelling.bean.model.SysUser;
import com.chennian.storytelling.dao.SysUserMapper;
import com.chennian.storytelling.service.SysPermissionService;
import org.springframework.stereotype.Component;
import java.util.List;

/** Re-read membership on authorization so role changes take effect in both processes. */
@Component
public class SysAuthorization implements StpInterface {
    private final SysUserMapper users;
    private final SysPermissionService permissions;

    public SysAuthorization(SysUserMapper users, SysPermissionService permissions) {
        this.users = users;
        this.permissions = permissions;
    }

    private SysUser active(Object id) {
        SysUser user = users.selectUserById(Long.valueOf(id.toString()));
        return user != null && Integer.valueOf(0).equals(user.getStatus()) &&
                Integer.valueOf(0).equals(user.getDelFlag()) ? user : null;
    }

    @Override public List<String> getPermissionList(Object id, String type) {
        SysUser user = active(id);
        if (user == null) return List.of();
        return user.isAdmin() ? List.of("*") : List.copyOf(permissions.getMenuPermission(user));
    }

    @Override public List<String> getRoleList(Object id, String type) {
        SysUser user = active(id);
        return user == null ? List.of() : List.copyOf(permissions.getRolePermission(user));
    }
}
