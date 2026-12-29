package com.chennian.storytelling.admin.config;

import com.chennian.storytelling.service.impl.ConferenceServiceEnhancedImpl;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer, HandshakeInterceptor {
    private final ConferenceServiceEnhancedImpl service;
    private final String[] origins;

    public WebSocketConfig(ConferenceServiceEnhancedImpl service,
            @Value("${app.security.allowed-origins:http://127.0.0.1:[*],http://localhost:[*]}") String[] origins) {
        this.service = service;
        this.origins = origins;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(service, "/api/conference/ws/{roomId}")
                .addInterceptors(this).setAllowedOriginPatterns(origins);
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler handler, Map<String, Object> attributes) {
        var uri = UriComponentsBuilder.fromUri(request.getURI()).build();
        var segments = uri.getPathSegments();
        String id = segments.get(segments.size() - 1);
        if (service.consumeTicket(id, uri.getQueryParams().getFirst("ticket"), attributes)) return true;
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        return false;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler handler, Exception exception) {}
}
