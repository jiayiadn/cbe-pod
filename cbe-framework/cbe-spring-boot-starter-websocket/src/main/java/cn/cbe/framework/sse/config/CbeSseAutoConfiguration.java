package cn.cbe.framework.sse.config;

import cn.cbe.framework.sse.core.sender.kafka.KafkaSseMessageConsumer;
import cn.cbe.framework.sse.core.sender.kafka.KafkaSseMessageSender;
import cn.cbe.framework.sse.core.sender.local.LocalSseMessageSender;
import cn.cbe.framework.sse.core.sender.rabbitmq.RabbitMQSseMessageConsumer;
import cn.cbe.framework.sse.core.sender.rabbitmq.RabbitMQSseMessageSender;
import cn.cbe.framework.sse.core.sender.redis.RedisSseMessageConsumer;
import cn.cbe.framework.sse.core.sender.redis.RedisSseMessageSender;
import cn.cbe.framework.sse.core.sender.rocketmq.RocketMQSseMessageConsumer;
import cn.cbe.framework.sse.core.sender.rocketmq.RocketMQSseMessageSender;
import cn.cbe.framework.mq.redis.config.CbeRedisMQConsumerAutoConfiguration;
import cn.cbe.framework.mq.redis.core.RedisMQTemplate;
import cn.cbe.framework.sse.core.controller.SseController;
import cn.cbe.framework.sse.core.session.SseEmitterSessionManager;
import cn.cbe.framework.sse.core.scheduler.SseHeartbeatScheduler;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.util.Assert;

/**
 * SSE 自动配置，默认关闭，通过 cbe.sse.enable=true 开启
 *
 * 1. 消息发送器按 cbe.sse.sender-type 创建，MQ 使用 cbe.sse.sender-xxx 配置，与 WebSocket 的发送器、消息、Consumer 相互独立
 * 2. Bean 名称统一使用 cbeSse 前缀，与 AI 等模块自有的 SSE 生成流隔离
 *
 * @author 芋道源码
 */
@AutoConfiguration(before = CbeRedisMQConsumerAutoConfiguration.class) // before CbeRedisMQConsumerAutoConfiguration 的原因是，需要保证 RedisSseMessageConsumer 先创建，才能创建 RedisMessageListenerContainer
@ConditionalOnProperty(prefix = "cbe.sse", name = "enable", havingValue = "true")
@EnableConfigurationProperties(SseProperties.class)
public class CbeSseAutoConfiguration {

    @Bean
    public SseEmitterSessionManager cbeSseEmitterSessionManager(SseProperties sseProperties) {
        return new SseEmitterSessionManager(sseProperties.getSendTimeout().toMillis());
    }

    @Bean
    public SseHeartbeatScheduler cbeSseHeartbeatScheduler(SseEmitterSessionManager cbeSseEmitterSessionManager,
                                                            SseProperties sseProperties) {
        return new SseHeartbeatScheduler(cbeSseEmitterSessionManager,
                sseProperties.getHeartbeatInterval().toMillis(), sseProperties.getSendTimeout().toMillis());
    }

    @Bean
    public SseController cbeSseController(SseEmitterSessionManager cbeSseEmitterSessionManager,
                                            SseProperties sseProperties) {
        return new SseController(cbeSseEmitterSessionManager, sseProperties);
    }

    // ==================== Sender 相关 ====================

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "cbe.sse", name = "sender-type", havingValue = "local", matchIfMissing = true)
    public static class LocalSseMessageSenderConfiguration {

        @Bean
        public LocalSseMessageSender cbeSseMessageSender(SseEmitterSessionManager cbeSseEmitterSessionManager,
                                                           SseProperties sseProperties) {
            return new LocalSseMessageSender(cbeSseEmitterSessionManager,
                    sseProperties.getSendTimeout().toMillis(), sseProperties.getMaxSendFailures());
        }

    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "cbe.sse", name = "sender-type", havingValue = "redis")
    public static class RedisSseMessageSenderConfiguration {

        @Bean
        public RedisSseMessageSender cbeSseMessageSender(SseEmitterSessionManager cbeSseEmitterSessionManager,
                                                           SseProperties sseProperties, RedisMQTemplate redisMQTemplate) {
            return new RedisSseMessageSender(cbeSseEmitterSessionManager,
                    sseProperties.getSendTimeout().toMillis(), sseProperties.getMaxSendFailures(), redisMQTemplate);
        }

        @Bean
        public RedisSseMessageConsumer cbeSseRedisMessageConsumer(RedisSseMessageSender cbeSseMessageSender) {
            return new RedisSseMessageConsumer(cbeSseMessageSender);
        }

    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "cbe.sse", name = "sender-type", havingValue = "rocketmq")
    public static class RocketMQSseMessageSenderConfiguration {

        @Bean
        public RocketMQSseMessageSender cbeSseMessageSender(SseEmitterSessionManager cbeSseEmitterSessionManager,
                                                              SseProperties sseProperties, RocketMQTemplate rocketMQTemplate) {
            String topic = sseProperties.getSenderRocketmq().getTopic();
            Assert.hasText(topic, "cbe.sse.sender-rocketmq.topic 不能为空");
            return new RocketMQSseMessageSender(cbeSseEmitterSessionManager,
                    sseProperties.getSendTimeout().toMillis(), sseProperties.getMaxSendFailures(), rocketMQTemplate, topic);
        }

        @Bean
        public RocketMQSseMessageConsumer cbeSseRocketMQMessageConsumer(RocketMQSseMessageSender cbeSseMessageSender) {
            return new RocketMQSseMessageConsumer(cbeSseMessageSender);
        }

    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "cbe.sse", name = "sender-type", havingValue = "rabbitmq")
    public static class RabbitMQSseMessageSenderConfiguration {

        @Bean
        public RabbitMQSseMessageSender cbeSseMessageSender(SseEmitterSessionManager cbeSseEmitterSessionManager,
                                                              SseProperties sseProperties, RabbitTemplate rabbitTemplate,
                                                              @Qualifier("cbeSseTopicExchange") TopicExchange cbeSseTopicExchange) {
            return new RabbitMQSseMessageSender(cbeSseEmitterSessionManager,
                    sseProperties.getSendTimeout().toMillis(), sseProperties.getMaxSendFailures(), rabbitTemplate, cbeSseTopicExchange);
        }

        @Bean
        public RabbitMQSseMessageConsumer cbeSseRabbitMQMessageConsumer(RabbitMQSseMessageSender cbeSseMessageSender) {
            return new RabbitMQSseMessageConsumer(cbeSseMessageSender);
        }

        /**
         * 创建 SSE 使用的 Topic Exchange
         */
        @Bean
        public TopicExchange cbeSseTopicExchange(SseProperties sseProperties) {
            String exchange = sseProperties.getSenderRabbitmq().getExchange();
            Assert.hasText(exchange, "cbe.sse.sender-rabbitmq.exchange 不能为空");
            return new TopicExchange(exchange,
                    true,  // durable: 是否持久化
                    false);  // exclusive: 是否排它
        }

    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "cbe.sse", name = "sender-type", havingValue = "kafka")
    public static class KafkaSseMessageSenderConfiguration {

        @Bean
        public KafkaSseMessageSender cbeSseMessageSender(SseEmitterSessionManager cbeSseEmitterSessionManager,
                                                           SseProperties sseProperties, KafkaTemplate<Object, Object> kafkaTemplate) {
            String topic = sseProperties.getSenderKafka().getTopic();
            Assert.hasText(topic, "cbe.sse.sender-kafka.topic 不能为空");
            return new KafkaSseMessageSender(cbeSseEmitterSessionManager,
                    sseProperties.getSendTimeout().toMillis(), sseProperties.getMaxSendFailures(), kafkaTemplate, topic);
        }

        @Bean
        public KafkaSseMessageConsumer cbeSseKafkaMessageConsumer(KafkaSseMessageSender cbeSseMessageSender) {
            return new KafkaSseMessageConsumer(cbeSseMessageSender);
        }

    }

}
