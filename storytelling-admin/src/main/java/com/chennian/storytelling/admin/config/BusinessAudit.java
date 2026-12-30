package com.chennian.storytelling.admin.config;

import cn.dev33.satoken.stp.StpUtil;
import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.core.MethodParameter;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Record successful commands only. Do not persist form values, query strings or credentials. */
@RestControllerAdvice(basePackages="com.chennian.storytelling.admin")
@Profile({"acceptance","business"})
@RequiredArgsConstructor
@Slf4j
public class BusinessAudit implements ResponseBodyAdvice<Object> {
    private final JdbcTemplate db;
    public boolean supports(MethodParameter method,Class<? extends HttpMessageConverter<?>> type){
        return ServerResponseEntity.class.isAssignableFrom(method.getParameterType());
    }
    public Object beforeBodyWrite(Object body,MethodParameter method,MediaType media,Class<? extends HttpMessageConverter<?>> type,
                                  ServerHttpRequest req,ServerHttpResponse res){
        String path=req.getURI().getPath();
        int pos=path.indexOf("/erp/");
        if(pos<0||HttpMethod.GET.equals(req.getMethod())||!(body instanceof ServerResponseEntity<?> result)||!result.isSuccess())return body;
        try {
            if(StpUtil.isLogin())db.update("INSERT INTO erp_operation_audit(actor_id,action,reference_no) VALUES(?,LEFT(?,180),LEFT(?,100))",
                SecurityUtils.getUserId(),req.getMethod()+" "+path.substring(pos),result.getData() instanceof java.util.UUID id?id.toString():null);
        }catch(RuntimeException failure){log.warn("无法记录操作审计：{}",method.getMethod().getName(),failure);}
        return body;
    }
}
