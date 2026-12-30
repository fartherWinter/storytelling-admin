package com.chennian.storytelling.api.config;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.HashSet;
import java.util.Set;

@Configuration
@Profile("mall-core")
public class MallIdentity implements WebMvcConfigurer, HandlerInterceptor {
    private final StringRedisTemplate redis;
    private final JdbcTemplate db;
    private final RestClient admin;
    static final String SESSION = "mall:session:";

    public MallIdentity(StringRedisTemplate redis, JdbcTemplate db, @Value("${ADMIN_BASE_URL:http://127.0.0.1:8085}") String url) {
        this.redis = redis;
        this.db = db;
        this.admin = RestClient.builder().baseUrl(url).build();
    }

    @Bean
    SecurityFilterChain storefrontSecurity(HttpSecurity http) throws Exception {
        return http.csrf(c -> c.ignoringRequestMatchers("/mall/**"))
                .authorizeHttpRequests(a -> a.requestMatchers("/mall/**", "/actuator/health", "/error").permitAll()
                        .anyRequest().denyAll()).build();
    }

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/mall/**")
                .excludePathPatterns("/mall/login/sendSms", "/mall/login/loginMobile");
    }

    @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String token = request.getHeader("token");
        if (token == null || token.isBlank()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if (token.startsWith("mall_")) {
            String value = redis.opsForValue().get(SESSION + token);
            if (value != null && db.queryForObject("SELECT COUNT(*) FROM mall_user WHERE id=? AND status=1", Integer.class, value) == 1) {
                request.setAttribute("mallUserId", Long.valueOf(value));
                return true;
            }
        } else {
            try {
                JsonNode result = admin.post().uri("/sys/login/getInfo").header("token", token).retrieve().body(JsonNode.class);
                if (result != null && "200".equals(result.path("code").asText())) {
                    JsonNode data = result.path("data");
                    long id = data.path("user").path("userId").asLong();
                    Set<String> grants = new HashSet<>();
                    data.path("permission").forEach(p -> grants.add(p.asText()));
                    if (id == 1) grants.add("*:*:*");
                    if (id <= 0 || !(grants.contains("*:*:*") || grants.contains("mall:operations:view"))) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
                    }
                    request.setAttribute("mallStaffId", id);
                    request.setAttribute("mallGrants", grants);
                    return true;
                }
            } catch (org.springframework.web.client.HttpClientErrorException e) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
            } catch (RestClientException e) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    private static Object attribute(String key) {
        return ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest().getAttribute(key);
    }
    public static Long userId() {
        if (attribute("mallUserId") instanceof Long id) return id;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
    public static void requireAdmin() {
        staff("mall:catalog:edit");
    }
    public static long staff(String permission) {
        if (attribute("mallStaffId") instanceof Long id && attribute("mallGrants") instanceof Set<?> grants
                && (grants.contains("*:*:*") || grants.contains(permission))) return id;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
