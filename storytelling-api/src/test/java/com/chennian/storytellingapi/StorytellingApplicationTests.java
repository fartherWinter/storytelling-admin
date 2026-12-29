package com.chennian.storytellingapi;

import com.chennian.storytelling.api.StorytellingApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes=StorytellingApplication.class, properties={
    "spring.datasource.url=jdbc:h2:mem:mall;MODE=MySQL", "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.cloud.discovery.enabled=false", "spring.cloud.nacos.discovery.enabled=false",
    "spring.autoconfigure.exclude=org.redisson.spring.starter.RedissonAutoConfigurationV2,org.springframework.boot.autoconfigure.mongo.MongoAutoConfiguration,org.springframework.boot.autoconfigure.data.mongo.MongoDataAutoConfiguration"})
@ActiveProfiles({"acceptance","mall-core"})
@AutoConfigureMockMvc
class StorytellingApplicationTests {
    @Autowired MockMvc http;
    @Autowired JdbcTemplate db;
    @MockBean StringRedisTemplate redis;
    @MockBean org.springframework.data.redis.connection.RedisConnectionFactory connectionFactory;

    @Test void anonymousCatalogWriteRejected() throws Exception {
        http.perform(post("/mall/product").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test void shopperCannotManageCatalogAndDisabledShopperLosesAccess() throws Exception {
        db.execute("CREATE TABLE IF NOT EXISTS mall_user(id bigint primary key, status int)");
        db.update("INSERT INTO mall_user(id,status) VALUES(7,1)");
        ValueOperations<String,String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("mall:session:mall_buyer")).thenReturn("7");
        http.perform(post("/mall/product").header("token", "mall_buyer").contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        db.update("UPDATE mall_user SET status=0 WHERE id=7");
        http.perform(get("/mall/category/top").header("token", "mall_buyer")).andExpect(status().isUnauthorized());
    }
}
