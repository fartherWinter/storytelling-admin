package com.chennian.storytelling.report;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class ReportAccess implements WebMvcConfigurer, HandlerInterceptor {
    private final RestClient client;
    public ReportAccess(@Value("${ADMIN_BASE_URL:http://127.0.0.1:8085}") String admin) {
        client = RestClient.builder().baseUrl(admin).build();
    }
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }
    public boolean preHandle(HttpServletRequest req, HttpServletResponse response, Object handler) {
        String token = req.getHeader("token");
        if (token == null || token.isBlank()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        JsonNode data;
        try {
            JsonNode result = client.post().uri("/sys/login/getInfo").header("token",token).retrieve().body(JsonNode.class);
            if (result == null || !"200".equals(result.path("code").asText())) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
            data = result.path("data");
        } catch (org.springframework.web.client.HttpClientErrorException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        } catch (RestClientException ex) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE); }
        boolean admin = data.path("user").path("userId").asLong() == 1;
        boolean view = false;
        for (JsonNode value : data.path("permission")) {
            admin |= "*:*:*".equals(value.asText());
            view |= "report:center:view".equals(value.asText());
        }
        if (!admin && (!view || !"GET".equals(req.getMethod()))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        req.setAttribute("report.owner", data.path("user").path("userId").asText());
        req.setAttribute("report.admin",admin);
        return true;
    }
    private static Object attr(String name) {
        return ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest().getAttribute(name);
    }
    public static String owner() { return (String)attr("report.owner"); }
    public static boolean readable(String owner) { return Boolean.TRUE.equals(attr("report.admin")) || owner().equals(owner); }
}
