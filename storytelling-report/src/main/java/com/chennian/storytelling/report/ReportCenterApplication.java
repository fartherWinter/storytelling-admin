package com.chennian.storytelling.report;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 报表中心微服务应用
 * 提供报表生成、导出和数据可视化功能
 *
 * @author chennian
 */
@SpringBootApplication
@MapperScan({"com.chennian.storytelling.report.mapper"})
public class ReportCenterApplication {

    // ReportAccess resolves the token for API calls; this service never uses cookie login.
    @org.springframework.context.annotation.Bean
    org.springframework.security.web.SecurityFilterChain reportSecurity(
            org.springframework.security.config.annotation.web.builders.HttpSecurity http) throws Exception {
        return http.csrf(c -> c.ignoringRequestMatchers("/api/**"))
                .authorizeHttpRequests(a -> a.requestMatchers("/api/**", "/error", "/actuator/health").permitAll()
                        .anyRequest().denyAll()).build();
    }

    public static void main(String[] args) {
        SpringApplication.run(ReportCenterApplication.class, args);
    }
}
