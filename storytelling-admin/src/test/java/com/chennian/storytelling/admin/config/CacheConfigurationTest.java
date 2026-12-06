package com.chennian.storytelling.admin.config;

import com.chennian.storytelling.common.cache.CacheConfig;
import com.chennian.storytelling.common.cache.MultiLevelCacheManager;
import com.chennian.storytelling.common.config.RedisCacheConfig;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class CacheConfigurationTest {
    @Test
    void allCacheConfigurationsHaveOneDefaultAndDistinctTiers() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class));
            context.register(CacheConfig.class, RedisCacheConfig.class, WorkflowCacheConfig.class);
            context.refresh();
            assertSame(context.getBean("redisCacheManager"), context.getBean(CacheManager.class));
            var multiLevel = context.getBean(MultiLevelCacheManager.class);
            assertSame(context.getBean("localCacheManager"),
                    ReflectionTestUtils.getField(multiLevel, "localCacheManager"));
            assertSame(context.getBean("redisCacheManager"),
                    ReflectionTestUtils.getField(multiLevel, "redisCacheManager"));
            assertNotNull(context.getBean("workflowCacheManager", CacheManager.class).getCache("userTasks"));
        }
    }
}
