package com.chennian.storytelling.api;

import com.chennian.storytelling.api.config.MallIdentity;
import com.chennian.storytelling.api.config.LocalMallLogin;
import com.chennian.storytelling.api.controller.mall.MallCoreController;
import com.chennian.storytelling.api.controller.mall.MallOperationsController;
import com.chennian.storytelling.service.mall.MallCoreService;
import com.chennian.storytelling.service.mall.MallOperationsService;
import com.chennian.storytelling.service.mall.MallFulfillmentService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.*;

@SpringBootApplication(scanBasePackages = "com.chennian.storytelling.api.bootstrap")
public class StorytellingApplication {
    public static void main(String[] args) {
        SpringApplication.run(StorytellingApplication.class, args);
    }

    @Configuration
    @Profile("!mall-core")
    @EnableFeignClients(basePackages = "com.chennian.storytelling.api.feign")
    @ComponentScan("com.chennian.storytelling.api")
    static class FullApi { }

    // No payment, messaging, mini-app or AI clients in the local storefront.
    @Configuration
    @Profile("mall-core")
    @Import({MallCoreController.class, MallCoreService.class, MallIdentity.class, LocalMallLogin.class,
            MallOperationsController.class, MallOperationsService.class, MallFulfillmentService.class})
    static class Storefront { }
}
