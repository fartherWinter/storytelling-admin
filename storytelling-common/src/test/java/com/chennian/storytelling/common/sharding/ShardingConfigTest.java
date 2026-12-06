package com.chennian.storytelling.common.sharding;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.*;

class ShardingConfigTest {

    @Test
    void incompleteShardingDataSourcesAreNotEnabledByDefault() {
        new ApplicationContextRunner().withUserConfiguration(ShardingConfig.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertTrue(context.getBeansOfType(DataSource.class).isEmpty());
        });
    }
}
