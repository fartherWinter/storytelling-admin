package com.chennian.storytelling.system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Import;
import com.chennian.storytelling.common.config.MybatisPlusConfig;
import com.chennian.storytelling.security.common.config.SecurityConfig;
import com.chennian.storytelling.security.common.config.TokenConfigure;
import com.chennian.storytelling.service.impl.*;

/**
 * 核心系统管理服务启动类
 * 提供用户管理、角色权限、部门管理等核心系统功能
 * 
 * @author chennian
 * @date 2024/12/19
 */
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients
@Import({MybatisPlusConfig.class, SecurityConfig.class, TokenConfigure.class,
        SysUserServiceImpl.class, SysMenuServiceImpl.class, SysDeptServiceImpl.class,
        SysRoleServiceImpl.class, SysPostServiceImpl.class, SysRoleMenuServiceImpl.class,
        SysPermissionServiceImpl.class, SysAuthorization.class, SysAccessAdvice.class})
public class SystemServiceApplication {
    
    public static void main(String[] args) {
        SpringApplication.run(SystemServiceApplication.class, args);
    }
}