package com.chennian.storytelling.admin.config;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminAuthenticationConfigTest {
    @Configuration
    @EnableWebMvc
    static class TestConfig {
        @Bean AdminAuthenticationConfig authenticationConfig() { return new AdminAuthenticationConfig(); }
        @Bean AdminAuthenticationExceptionHandler authenticationHandler() {
            return new AdminAuthenticationExceptionHandler();
        }
        @Bean Endpoints endpoints() { return new Endpoints(); }
    }

    @RestController
    static class Endpoints {
        @PostMapping({"/erp/customer/page", "/sys/login/getInfo", "/sys/login/logout",
                "/sys/login/captchaImage", "/sys/login/login"})
        public String endpoint() { return "reached"; }
    }

    @Test
    void anonymousRequestsAreRejectedExceptTheTwoLoginEndpoints() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext();
             var stp = mockStatic(StpUtil.class)) {
            context.setServletContext(new MockServletContext());
            context.register(TestConfig.class);
            context.refresh();
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
            stp.when(StpUtil::checkLogin).thenThrow(
                    NotLoginException.newInstance("login", NotLoginException.NOT_TOKEN, "not logged in", null));

            for (String path : new String[] {"/erp/customer/page", "/sys/login/getInfo", "/sys/login/logout"}) {
                mvc.perform(post(path)).andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.code").value("A00004"));
            }
            mvc.perform(post("/sys/login/captchaImage")).andExpect(status().isOk());
            mvc.perform(post("/sys/login/login")).andExpect(status().isOk());
        }
    }

    @Test
    void authenticatedRequestReachesItsHandler() throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext();
             var stp = mockStatic(StpUtil.class)) {
            context.setServletContext(new MockServletContext());
            context.register(TestConfig.class);
            context.refresh();
            MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
            mvc.perform(post("/erp/customer/page")).andExpect(status().isOk())
                    .andExpect(content().string("reached"));
            stp.verify(StpUtil::checkLogin);
        }
    }
}
