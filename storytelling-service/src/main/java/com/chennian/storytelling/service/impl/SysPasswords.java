package com.chennian.storytelling.service.impl;

import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.bean.model.SysUser;
import com.chennian.storytelling.common.exception.StorytellingBindException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.nio.charset.StandardCharsets;

final class SysPasswords {
    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();
    private SysPasswords() {}

    static String encode(String raw) {
        if (raw == null || raw.isBlank() || raw.length() < 8 || raw.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new StorytellingBindException("密码至少 8 位，UTF-8 长度不得超过 72 字节");
        }
        return ENCODER.encode(raw);
    }

    static boolean verify(SysUser user, String raw) {
        if (raw == null || user.getPassword() == null) return false;
        if (user.getPassword().startsWith("$2")) return ENCODER.matches(raw, user.getPassword());
        if (!SecurityUtils.secureMd5(raw + user.getSalt()).equals(user.getPassword())) return false;
        user.setPassword(ENCODER.encode(raw));
        user.setSalt("");
        return true;
    }
}
