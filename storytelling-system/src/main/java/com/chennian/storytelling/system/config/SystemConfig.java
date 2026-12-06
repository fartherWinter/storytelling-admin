package com.chennian.storytelling.system.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;

/**
 * 系统服务配置类
 * 
 * @author chennian
 * @date 2024/12/19
 */
@Configuration
public class SystemConfig {

    /**
     * OpenAPI配置
     */
    @Bean
    public OpenAPI systemOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("核心系统管理服务API")
                        .description("提供用户管理、角色权限、部门管理、菜单管理等核心系统功能")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("chennian")
                                .email("chennian@storytelling.com")
                                .url("https://github.com/storytelling"))
                        .license(new License()
                                .name("MIT License")
                                .url("https://opensource.org/licenses/MIT")));
    }

    /**
     * CORS跨域配置
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        
        // 允许的源
        configuration.setAllowedOriginPatterns(Arrays.asList("*"));
        
        // 允许的HTTP方法
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        
        // 允许的请求头
        configuration.setAllowedHeaders(Arrays.asList("*"));
        
        // 允许携带凭证
        configuration.setAllowCredentials(true);
        
        // 预检请求的缓存时间
        configuration.setMaxAge(3600L);
        
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        
        return source;
    }

    /**
     * 系统配置属性
     */
    @Configuration
    @ConfigurationProperties(prefix = "storytelling.system")
    public static class SystemProperties {
        
        private String name = "核心系统管理服务";
        private String version = "1.0.0";
        private String description = "提供用户管理、角色权限、部门管理等核心系统功能";
        private boolean captchaEnabled = true;
        private String passwordEncoder = "bcrypt";
        private String defaultPassword = "123456";
        private String defaultAvatar = "/static/images/profile.jpg";
        
        // Getters and Setters
        public String getName() {
            return name;
        }
        
        public void setName(String name) {
            this.name = name;
        }
        
        public String getVersion() {
            return version;
        }
        
        public void setVersion(String version) {
            this.version = version;
        }
        
        public String getDescription() {
            return description;
        }
        
        public void setDescription(String description) {
            this.description = description;
        }
        
        public boolean isCaptchaEnabled() {
            return captchaEnabled;
        }
        
        public void setCaptchaEnabled(boolean captchaEnabled) {
            this.captchaEnabled = captchaEnabled;
        }
        
        public String getPasswordEncoder() {
            return passwordEncoder;
        }
        
        public void setPasswordEncoder(String passwordEncoder) {
            this.passwordEncoder = passwordEncoder;
        }
        
        public String getDefaultPassword() {
            return defaultPassword;
        }
        
        public void setDefaultPassword(String defaultPassword) {
            this.defaultPassword = defaultPassword;
        }
        
        public String getDefaultAvatar() {
            return defaultAvatar;
        }
        
        public void setDefaultAvatar(String defaultAvatar) {
            this.defaultAvatar = defaultAvatar;
        }
    }
}