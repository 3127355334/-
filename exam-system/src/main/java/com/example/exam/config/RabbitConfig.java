package com.example.exam.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {
    public static final String EXCHANGE = "exam.exchange";
    public static final String QUEUE = "exam.grade.queue";
    public static final String ROUTING_KEY = "exam.grade";

    @Bean
    public TopicExchange examExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public Queue gradeQueue() {
        return new Queue(QUEUE, true);
    }

    @Bean
    public Binding gradeBinding(Queue gradeQueue, TopicExchange examExchange) {
        return BindingBuilder.bind(gradeQueue).to(examExchange).with(ROUTING_KEY);
    }

    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient() {
        Config config = new Config();
        config.useSingleServer().setAddress("redis://127.0.0.1:6379");
        return Redisson.create(config);
    }
}
