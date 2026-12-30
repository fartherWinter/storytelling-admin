package com.chennian.storytelling.workflow.config;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Only the token header is accepted. No session cookie, client identity or role header is trusted. */
@Configuration
@Profile({"acceptance", "business"})
public class AdminWorkflowSecurity {
    @Bean
    SecurityFilterChain adminWorkflowChain(HttpSecurity http, @Value("${workflow.admin-base-url}") String baseUrl)
            throws Exception {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);
        var admin = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.disable())
                .addFilterBefore(new AdminIdentityFilter(admin), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> error(res, 401))
                        .accessDeniedHandler((req, res, ex) -> error(res, 403)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/workflow/approval/deploy", "/workflow/approval/*/suspend",
                                "/workflow/approval/*/resume").hasAuthority("workflow:admin")
                        .requestMatchers("/workflow/approval/**").hasAuthority("workflow:approval:use")
                        .requestMatchers("/workflow/transfer-approvals/queue")
                            .hasAnyAuthority("erp:inventory:transfer", "workflow:transfer:review")
                        .requestMatchers("/workflow/trade-approvals/*/*/decision").hasAuthority("erp:trade:review")
                        .requestMatchers(HttpMethod.POST, "/workflow/trade-approvals/*/*").hasAuthority("erp:trade:edit")
                        .requestMatchers(HttpMethod.GET, "/workflow/trade-approvals/*/*")
                            .hasAnyAuthority("erp:trade:review","erp:trade:edit","erp:trade:fulfill")
                        .requestMatchers("/workflow/transfer-approvals/inbox","/workflow/transfer-approvals/*/decision")
                            .hasAuthority("workflow:transfer:review")
                        .requestMatchers("/workflow/transfer-approvals/**").hasAuthority("erp:inventory:transfer")
                        // Legacy engine management includes unrestricted deployment and process variables.
                        .requestMatchers("/workflow/**").hasAuthority("workflow:admin")
                        .anyRequest().denyAll())
                .build();
    }

    private static void error(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"success\":false,\"code\":\"" + status + "\"}");
    }

    static final class AdminIdentityFilter extends OncePerRequestFilter {
        private final RestClient admin;

        AdminIdentityFilter(RestClient admin) {
            this.admin = admin;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String token = request.getHeader("token");
            if (token == null || token.isBlank() || request.getServletPath().equals("/actuator/health")) {
                chain.doFilter(request, response);
                return;
            }
            JsonNode result;
            try {
                result = admin.post().uri("/sys/login/getInfo").header("token", token).retrieve().body(JsonNode.class);
            } catch (RestClientResponseException e) {
                error(response, e.getStatusCode().is4xxClientError() ? 401 : 503);
                return;
            } catch (RestClientException e) {
                error(response, 503);
                return;
            }
            if (result == null || !"200".equals(result.path("code").asText())) {
                error(response, 401);
                return;
            }
            JsonNode data = result.path("data");
            String userId = data.path("user").path("userId").asText("");
            if (!userId.matches("[1-9][0-9]{0,18}")) {
                error(response, 401);
                return;
            }
            String[] claimedIds = request.getParameterValues("userId");
            if (claimedIds != null && !Arrays.stream(claimedIds).allMatch(userId::equals)) {
                error(response, 403);
                return;
            }
            Set<String> permissions = new HashSet<>();
            data.path("permission").forEach(p -> permissions.add(p.asText()));
            if ("1".equals(userId) || permissions.contains("*:*:*")) {
                permissions.add("workflow:admin");
                permissions.add("workflow:approval:use");
                permissions.add("erp:inventory:transfer");
                permissions.add("workflow:transfer:review");
                permissions.addAll(Set.of("erp:trade:review","erp:trade:edit","erp:trade:fulfill"));
            }
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(userId, null,
                    permissions.stream().filter(s -> !s.isBlank()).map(SimpleGrantedAuthority::new).toList()));
            SecurityContextHolder.setContext(context);
            chain.doFilter(request, response);
        }
    }
}
