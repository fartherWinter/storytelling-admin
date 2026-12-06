package com.chennian.storytelling.service;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.dao.SysDeptMapper;
import com.chennian.storytelling.dao.SysUserMapper;
import com.chennian.storytelling.service.impl.SysDeptServiceImpl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SecurityIdentityRegressionTest {
    @Test
    void identityComesFromSaTokenWithoutUserHeaders() {
        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertEquals(42L, SecurityUtils.getUserId());
            assertEquals(42, SecurityUtils.getUser());
        }
    }

    @Test
    void nameComesFromAuthenticatedSession() {
        try (var stp = mockStatic(StpUtil.class)) {
            var session = mock(SaSession.class);
            when(session.get("userName")).thenReturn("admin");
            stp.when(StpUtil::getSession).thenReturn(session);
            assertEquals("admin", SecurityUtils.getUserName());
            stp.verify(StpUtil::checkLogin);
        }
    }

    @Test
    void unsupportedDepartmentScopeDoesNotSilentlyGrantAccess() {
        var service = new SysDeptServiceImpl(mock(SysDeptMapper.class), mock(SysUserMapper.class));
        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(2L);
            assertThrows(ServiceException.class, () -> service.checkDeptDataScope(1L));
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            assertDoesNotThrow(() -> service.checkDeptDataScope(1L));
        }
    }
}
