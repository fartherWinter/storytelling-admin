package com.chennian.gateway.filter;

import brave.Span;
import brave.Tracer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

/**
 * Gateway 链路追踪全局过滤器
 * 
 * @author chennian
 * @since 2024-01-01
 */
@Component
@Slf4j
public class TracingGlobalFilter implements GlobalFilter, Ordered {
    
    @Autowired
    private Tracer tracer;
    
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        ServerHttpResponse response = exchange.getResponse();
        
        // 生成请求ID
        String requestId = UUID.randomUUID().toString();
        String path = request.getPath().value();
        response.getHeaders().set("X-Request-Id", requestId);
        var downstream = exchange.mutate().request(request.mutate().header("X-Request-Id", requestId).build()).build();
        
        // 创建 Span
        Span span = tracer.nextSpan()
                .name("gateway-" + request.getMethod().name())
                .tag("http.method", request.getMethod().name())
                .tag("http.path", path)
                .tag("request.id", requestId)
                .tag("component", "spring-cloud-gateway")
                .start();
        
        // 添加路由信息
        Route route = exchange.getAttribute(GATEWAY_ROUTE_ATTR);
        if (route != null) {
            span.tag("gateway.route.id", route.getId());
        }
        
        // 添加请求头信息
        String userAgent = request.getHeaders().getFirst("User-Agent");
        if (userAgent != null) {
            span.tag("http.user_agent", userAgent);
        }
        
        String clientIp = getClientIp(request);
        span.tag("client.ip", clientIp);
        
        // 记录开始时间
        long startTime = System.currentTimeMillis();
        
        try (Tracer.SpanInScope ws = tracer.withSpanInScope(span)) {
            log.info("Gateway Request [{}]: {} {} from {}", 
                    requestId, request.getMethod(), path, clientIp);
            
            return chain.filter(downstream)
                    .doOnSuccess(aVoid -> {
                        // 请求成功
                        long duration = System.currentTimeMillis() - startTime;
                        int status = response.getStatusCode() == null ? 200 : response.getStatusCode().value();
                        span.tag("http.status_code", String.valueOf(status))
                            .tag("duration.ms", String.valueOf(duration));
                        
                        log.info("Gateway Response [{}]: {} - {}ms", 
                                requestId, response.getStatusCode(), duration);
                        
                    })
                    .doOnError(throwable -> {
                        // 请求异常
                        long duration = System.currentTimeMillis() - startTime;
                        span.error(throwable)
                            .tag("duration.ms", String.valueOf(duration));
                        
                        log.error("Gateway Error [{}]: {} - {}ms, error: {}", 
                                requestId, path, duration, throwable.getClass().getSimpleName());
                        
                    })
                    .doFinally(signalType -> {
                        // 确保 Span 被关闭
                        span.finish();
                    });
        }
    }
    
    /**
     * 获取客户端真实IP
     */
    private String getClientIp(ServerHttpRequest request) {
        String xForwardedFor = request.getHeaders().getFirst("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty() && !"unknown".equalsIgnoreCase(xForwardedFor)) {
            return xForwardedFor.split(",")[0].trim();
        }
        
        String xRealIp = request.getHeaders().getFirst("X-Real-IP");
        if (xRealIp != null && !xRealIp.isEmpty() && !"unknown".equalsIgnoreCase(xRealIp)) {
            return xRealIp;
        }
        
        String remoteAddr = request.getRemoteAddress() != null ? 
                request.getRemoteAddress().getAddress().getHostAddress() : "unknown";
        
        return remoteAddr;
    }
    
    @Override
    public int getOrder() {
        // 设置较高优先级，确保在其他过滤器之前执行
        return -100;
    }
}
