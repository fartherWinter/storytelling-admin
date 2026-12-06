package com.chennian.storytelling.admin.config;

import cn.dev33.satoken.exception.NotLoginException;
import com.chennian.storytelling.common.response.ResponseEnum;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.chennian.storytelling.admin")
public class AdminAuthenticationExceptionHandler {
    @ExceptionHandler(NotLoginException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public ServerResponseEntity<Void> notLoggedIn(NotLoginException exception) {
        return ServerResponseEntity.fail(ResponseEnum.UNAUTHORIZED);
    }
}
