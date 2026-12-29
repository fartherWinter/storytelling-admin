package com.chennian.storytelling.service.impl;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = {"com.chennian.storytelling.admin", "com.chennian.storytelling.system"})
public class SysAccessAdvice {
    @ExceptionHandler(NotLoginException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ServerResponseEntity<Void> unauthorized() {
        return ServerResponseEntity.fail(401, "请先登录");
    }

    @ExceptionHandler({NotPermissionException.class, NotRoleException.class, SecurityException.class})
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public ServerResponseEntity<Void> forbidden() {
        return ServerResponseEntity.fail(403, "当前用户无操作权限");
    }
}
