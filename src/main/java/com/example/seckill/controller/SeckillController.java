package com.example.seckill.controller;

import com.example.seckill.service.SeckillService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/seckill")
public class SeckillController {

    private final SeckillService seckillService;

    public SeckillController(SeckillService seckillService) {
        this.seckillService = seckillService;
    }

    @PostMapping("/{goodsId}")
    public Map<String, Object> seckill(@PathVariable long goodsId, @RequestParam String userId) {
        return seckillService.seckill(goodsId, userId);
    }

    @GetMapping("/stock/{goodsId}")
    public Map<String, Object> stock(@PathVariable long goodsId) {
        return Map.of("goodsId", goodsId, "redisStock", seckillService.redisStock(goodsId));
    }

    @GetMapping("/orders/count")
    public Map<String, Object> orderCount() {
        return Map.of("count", seckillService.orderCount());
    }

    @PostMapping("/reset")
    public Map<String, Object> reset(@RequestParam(defaultValue = "1") long goodsId,
                                     @RequestParam(defaultValue = "1000000") int stock) {
        seckillService.reset(goodsId, stock);
        return Map.of("ok", true, "goodsId", goodsId, "stock", stock);
    }
}
