package com.chennian.storytelling.admin.config;

import com.chennian.storytelling.common.mq.AsyncMessageProcessor;
import com.chennian.storytelling.common.mq.MessageQueueConfig;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class OptionalRocketMqTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(MessageQueueConfig.class, AsyncMessageProcessor.class);

    @Test
    void unconfiguredRocketMqDoesNotStartClients() {
        context.run(application -> {
            assertThat(application).hasNotFailed();
            assertThat(application).doesNotHaveBean(DefaultMQProducer.class);
            assertThat(application).doesNotHaveBean(DefaultMQPushConsumer.class);
            assertThat(application).doesNotHaveBean(AsyncMessageProcessor.class);
        });
    }

    @Test
    void explicitlyDisabledRocketMqDoesNotStartClients() {
        context.withPropertyValues("storytelling.rocketmq.enabled=false").run(application -> {
            assertThat(application).hasNotFailed();
            assertThat(application).doesNotHaveBean(MessageQueueConfig.class);
            assertThat(application).doesNotHaveBean(AsyncMessageProcessor.class);
        });
    }
}
