package com.chennian.storytelling.system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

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
@ComponentScan(basePackages = {
    "com.chennian.storytelling.system",
    "com.chennian.storytelling.common",
    "com.chennian.storytelling.service",
    "com.chennian.storytelling.dao",
    "com.chennian.security.admin"
})
public class SystemServiceApplication {
    
    public static void main(String[] args) {
        SpringApplication.run(SystemServiceApplication.class, args);
    }
}