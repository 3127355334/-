package com.example.seckill.service;

import com.example.seckill.config.RabbitConfig;
import com.example.seckill.mapper.GoodsMapper;
import com.example.seckill.mapper.OrderMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class SeckillService {

    /** 库存预扣：Lua 原子校验 + 扣减，返回 -2 表示售罄。 */
    private static final DefaultRedisScript<Long> STOCK_SCRIPT = new DefaultRedisScript<>(
        "local s = redis.call('get', KEYS[1]) "
        + "if not s then return -1 end "
        + "if tonumber(s) <= 0 then return -2 end "
        + "return redis.call('decr', KEYS[1])", Long.class);

    /** 令牌桶：capacity 容量、rate 每秒补充速率，返回 1 通过、0 限流。 */
    private static final DefaultRedisScript<Long> TOKEN_BUCKET_SCRIPT = new DefaultRedisScript<>(
        "local capacity = tonumber(ARGV[1]) "
        + "local rate = tonumber(ARGV[2]) "
        + "local now = tonumber(ARGV[3]) "
        + "local data = redis.call('HMGET', KEYS[1], 'tokens', 'ts') "
        + "local tokens = tonumber(data[1]) "
        + "local ts = tonumber(data[2]) "
        + "if tokens == nil then tokens = capacity ts = now end "
        + "tokens = math.min(capacity, tokens + (now - ts) * rate / 1000) "
        + "if tokens < 1 then redis.call('HMSET', KEYS[1], 'tokens', tokens, 'ts', now) "
        + "redis.call('PEXPIRE', KEYS[1], 1000) return 0 end "
        + "tokens = tokens - 1 "
        + "redis.call('HMSET', KEYS[1], 'tokens', tokens, 'ts', now) "
        + "redis.call('PEXPIRE', KEYS[1], 1000) return 1", Long.class);

    private static final String STOCK_KEY = "seckill:stock:";
    private static final String RATE_KEY = "seckill:rate:bucket";
    private static final String USER_KEY = "seckill:user:";
    private static final long GOODS_ID = 1L;
    private static final int BUCKET_CAPACITY = 200000;
    private static final int BUCKET_RATE_PER_SEC = 100000;

    private final StringRedisTemplate redis;
    private final RabbitTemplate rabbitTemplate;
    private final GoodsMapper goodsMapper;
    private final OrderMapper orderMapper;
    private final ObjectMapper objectMapper;

    public SeckillService(StringRedisTemplate redis, RabbitTemplate rabbitTemplate,
                          GoodsMapper goodsMapper, OrderMapper orderMapper,
                          ObjectMapper objectMapper) {
        this.redis = redis;
        this.rabbitTemplate = rabbitTemplate;
        this.goodsMapper = goodsMapper;
        this.orderMapper = orderMapper;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void initStock() {
        Integer stock = goodsMapper.findStock(GOODS_ID);
        if (stock != null) {
            redis.opsForValue().set(STOCK_KEY + GOODS_ID, String.valueOf(stock));
        }
    }

    public Map<String, Object> seckill(long goodsId, String userId) {
        Map<String, Object> result = new HashMap<>();
        Long bucket = redis.execute(TOKEN_BUCKET_SCRIPT, java.util.List.of(RATE_KEY),
            String.valueOf(BUCKET_CAPACITY), String.valueOf(BUCKET_RATE_PER_SEC),
            String.valueOf(System.currentTimeMillis()));
        if (bucket == null || bucket == 0L) {
            result.put("code", 3);
            result.put("msg", "请求过于频繁，请稍后再试");
            return result;
        }
        Boolean first = redis.opsForValue().setIfAbsent(USER_KEY + goodsId + ":" + userId, "1", 120, TimeUnit.SECONDS);
        if (Boolean.FALSE.equals(first)) {
            result.put("code", 2);
            result.put("msg", "请勿重复下单");
            return result;
        }
        Long stock = redis.execute(STOCK_SCRIPT, java.util.List.of(STOCK_KEY + goodsId));
        if (stock == null || stock == -2L) {
            result.put("code", 1);
            result.put("msg", "已售罄");
            return result;
        }
        if (stock == -1L) {
            result.put("code", 4);
            result.put("msg", "库存未初始化");
            return result;
        }
        try {
            Map<String, Object> msg = new HashMap<>();
            msg.put("userId", userId);
            msg.put("goodsId", goodsId);
            rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING_KEY,
                objectMapper.writeValueAsString(msg));
        } catch (Exception e) {
            redis.opsForValue().increment(STOCK_KEY + goodsId);
            result.put("code", 5);
            result.put("msg", "系统繁忙，请重试");
            return result;
        }
        result.put("code", 0);
        result.put("msg", "秒杀成功，正在排队创建订单");
        return result;
    }

    public long redisStock(long goodsId) {
        String value = redis.opsForValue().get(STOCK_KEY + goodsId);
        return value == null ? -1 : Long.parseLong(value);
    }

    public long orderCount() {
        return orderMapper.count();
    }

    public void reset(long goodsId, int stock) {
        orderMapper.clear();
        goodsMapper.updateStock(goodsId, stock);
        redis.opsForValue().set(STOCK_KEY + goodsId, String.valueOf(stock));
        redis.delete(RATE_KEY);
    }
}
