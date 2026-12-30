package com.chennian.storytelling.admin.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.TimeUnit;

import static com.chennian.storytelling.common.constant.InventoryEvents.QUEUE;

@Configuration
@EnableScheduling
@Profile({"acceptance", "business"})
public class InventoryPublisher {
    private static final Logger log = LoggerFactory.getLogger(InventoryPublisher.class);
    private final RabbitTemplate publisher;
    private final JdbcTemplate db;

    public InventoryPublisher(ConnectionFactory connection, JdbcTemplate db) {
        this.db = db;
        publisher = new RabbitTemplate(connection);
        publisher.setMandatory(true);
    }

    @Bean
    Queue inventoryEvents() { return new Queue(QUEUE, true); }

    @Scheduled(initialDelay = 4000, fixedDelay = 1000)
    public void publish() {
        var pending = db.queryForList("""
                SELECT id FROM domain_event_outbox WHERE published_at IS NULL ORDER BY id LIMIT 100
                """, Long.class);
        for (Long id : pending) {
            try {
                var confirmation = new CorrelationData();
                publisher.convertAndSend("", QUEUE, id.toString(), confirmation);
                if (!confirmation.getFuture().get(5, TimeUnit.SECONDS).isAck() || confirmation.getReturned() != null) {
                    log.warn("库存事件 {} 未确认，保留待投递记录", id);
                    return;
                }
                db.update("UPDATE domain_event_outbox SET published_at=CURRENT_TIMESTAMP(3) WHERE id=?", id);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception error) {
                log.warn("库存事件 {} 将重试：{}", id, error.getClass().getSimpleName());
                return;
            }
        }
    }
}
