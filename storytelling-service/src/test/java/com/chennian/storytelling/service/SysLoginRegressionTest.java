package com.chennian.storytelling.service;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.model.SysUser;
import com.chennian.storytelling.common.constant.CacheConstants;
import com.chennian.storytelling.common.exception.StorytellingBindException;
import com.chennian.storytelling.common.exception.user.CaptchaException;
import com.chennian.storytelling.common.exception.user.CaptchaExpireException;
import com.chennian.storytelling.common.redis.RedisCache;
import com.chennian.storytelling.dao.SysUserMapper;
import com.chennian.storytelling.service.impl.SysLoginServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SysLoginRegressionTest {
    private final RedisCache cache = mock(RedisCache.class);
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final SysLoginServiceImpl service =
            new SysLoginServiceImpl(mock(SysUserService.class), cache, users);
    private final String captchaKey = CacheConstants.CAPTCHA_CODE_KEY + "test-id";

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(service, "timeout", 3600L);
    }

    private SysUser user(Integer status) {
        SysUser user = new SysUser();
        user.setUserId(1L);
        user.setUserName("admin");
        user.setStatus(status);
        user.setSalt("test-salt");
        user.setPassword(SecurityUtils.secureMd5("test-password" + user.getSalt()));
        when(users.selectUserByName("admin")).thenReturn(user);
        return user;
    }

    @Test
    void normalIntegerStatusCanLogInWithSaltedPassword() {
        when(cache.getCacheObject(captchaKey)).thenReturn("Ab12");
        SysUser user = user(0);
        try (var stp = mockStatic(StpUtil.class)) {
            SaSession session = mock(SaSession.class);
            SaTokenInfo info = new SaTokenInfo();
            info.tokenValue = "test-token";
            stp.when(StpUtil::getSession).thenReturn(session);
            stp.when(StpUtil::getTokenInfo).thenReturn(info);

            assertEquals("test-token", service.login("admin", "test-password", "aB12", "test-id").getKey());
            verify(users).updateById(user);
            assertTrue(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().matches("test-password", user.getPassword()));
            assertEquals("", user.getSalt());
            verify(session).set("userName", "admin");
            verify(cache).deleteObject(captchaKey);
            stp.verify(() -> StpUtil.login(1L));
        }
    }

    @Test
    void disabledAndUnknownStatusesCannotLogIn() {
        when(cache.getCacheObject(captchaKey)).thenReturn("1234");
        for (Integer status : new Integer[] {1, null}) {
            user(status);
            assertThrows(StorytellingBindException.class,
                    () -> service.login("admin", "test-password", "1234", "test-id"));
        }
        verify(users, never()).updateById(any(SysUser.class));
    }

    @Test
    void wrongPasswordDoesNotCreateSession() {
        when(cache.getCacheObject(captchaKey)).thenReturn("1234");
        user(0);
        try (var stp = mockStatic(StpUtil.class)) {
            assertThrows(StorytellingBindException.class,
                    () -> service.login("admin", "wrong-password", "1234", "test-id"));
            stp.verifyNoInteractions();
        }
        verify(users, never()).updateById(any(SysUser.class));
    }

    @Test
    void expiredCaptchaDoesNotQueryUser() {
        assertThrows(CaptchaExpireException.class,
                () -> service.login("admin", "test-password", "1234", "test-id"));
        verifyNoInteractions(users);
    }

    @Test
    void missingOrWrongCaptchaIsRejectedAndConsumed() {
        when(cache.getCacheObject(captchaKey)).thenReturn("1234");
        assertThrows(CaptchaException.class,
                () -> service.login("admin", "test-password", null, "test-id"));
        assertThrows(CaptchaException.class,
                () -> service.login("admin", "test-password", "wrong", "test-id"));
        verify(cache, times(2)).deleteObject(captchaKey);
        verifyNoInteractions(users);
    }
}
