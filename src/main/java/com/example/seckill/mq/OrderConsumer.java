package com.example.seckill.mq;

import com.example.seckill.config.RabbitConfig;
import com.example.seckill.mapper.OrderMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.TimeUnit;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

@Component
public class OrderConsumer {

    private final OrderMapper orderMapper;
    private final ObjectMapper objectMapper;
    private final RedissonClient redisson;

    public OrderConsumer(OrderMapper orderMapper, ObjectMapper objectMapper, RedissonClient redisson) {
        this.orderMapper = orderMapper;
        this.objectMapper = objectMapper;
        this.redisson = redisson;
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void onMessage(String payload) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            String userId = node.get("userId").asText();
            long goodsId = node.get("goodsId").asLong();
            RLock lock = redisson.getLock("seckill:lock:" + goodsId + ":" + userId);
            lock.lock(2, TimeUnit.SECONDS);
            try {
                orderMapper.insert(userId, goodsId);
            } catch (DuplicateKeyException ignored) {
                // 唯一索引兜底：同一用户同一商品只保留一条订单
            } finally {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }
        } catch (Exception e) {
            // 消费异常交给重试/日志；演示环境直接打印
            System.err.println("consume failed: " + payload + " -> " + e.getMessage());
        }
    }
}
