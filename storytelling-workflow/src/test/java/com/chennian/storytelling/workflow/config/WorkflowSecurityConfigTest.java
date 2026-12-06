package com.chennian.storytelling.workflow.config;

import com.chennian.storytelling.workflow.controller.WorkflowTaskController;
import com.chennian.storytelling.workflow.exception.GlobalExceptionHandler;
import com.chennian.storytelling.workflow.service.WorkflowTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.mockito.Mockito.mock;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = WorkflowSecurityConfigTest.TestConfig.class)
class WorkflowSecurityConfigTest {
    @Configuration
    @EnableWebMvc
    @Import({WorkflowSecurityConfig.class, WorkflowTaskController.class, GlobalExceptionHandler.class})
    static class TestConfig {
        @Bean
        WorkflowTaskService workflowTaskService() {
            return mock(WorkflowTaskService.class);
        }
    }

    @Autowired
    private WebApplicationContext context;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void anonymousWorkflowAccessRequiresAuthentication() throws Exception {
        mvc.perform(get("/workflow/task/task-1").header("Accept", "application/json"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedMutationWithoutCsrfIsForbidden() throws Exception {
        mvc.perform(post("/workflow/task/task-1/claim").param("userId", "alice").with(user("alice")))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticatedMutationWithCsrfReachesController() throws Exception {
        mvc.perform(post("/workflow/task/task-1/claim").param("userId", "alice")
                        .with(user("alice")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
    }
}
