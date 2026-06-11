package com.jesper.seckill.service;

import com.google.common.util.concurrent.RateLimiter;
import com.jesper.seckill.dto.GoodsDto;
import com.jesper.seckill.entity.OrderInfo;
import com.jesper.seckill.entity.SeckillOrder;
import com.jesper.seckill.entity.User;
import com.jesper.seckill.rabbitmq.MQSender;
import com.jesper.seckill.rabbitmq.OrderTimeoutMessage;
import com.jesper.seckill.rabbitmq.SeckillMessage;
import com.jesper.seckill.redis.GoodsKey;
import com.jesper.seckill.redis.RedisService;
import com.jesper.seckill.redis.SeckillKey;
import com.jesper.seckill.result.CodeMsg;
import com.jesper.seckill.result.Result;
import com.jesper.seckill.util.UUIDUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Created by jiangyunxiong on 2018/5/23.
 */
@Service
public class SeckillService implements InitializingBean {

    @Autowired
    GoodsService goodsService;

    @Autowired
    OrderService orderService;

    @Autowired
    RedisService redisService;

    @Autowired
    MQSender sender;

    //基于令牌桶算法的限流实现类
    private RateLimiter rateLimiter = RateLimiter.create(10);

    //本地售罄标记，只记录本机已经确认卖完的商品，减少无效Redis访问
    private ConcurrentHashMap<Long, Boolean> localOverMap = new ConcurrentHashMap<Long, Boolean>();

    @Override
    public void afterPropertiesSet() {
        List<GoodsDto> goodsList = goodsService.listGoodsDto();
        if (goodsList == null) {
            return;
        }
        for (GoodsDto goods : goodsList) {
            if (goods == null || goods.getId() == null) {
                continue;
            }
            redisService.set(GoodsKey.getGoodsStock, "" + goods.getId(), goods.getStockCount());
            if (goods.getStockCount() != null && goods.getStockCount() > 0) {
                localOverMap.remove(goods.getId());
                clearGoodsOver(goods.getId());
            } else {
                localOverMap.put(goods.getId(), true);
                setGoodsOver(goods.getId());
            }
        }
    }

    public Result<String> enqueueSeckill(User user, long goodsId) {
        if (!rateLimiter.tryAcquire(1000, TimeUnit.MILLISECONDS)) {
            return Result.error(CodeMsg.ACCESS_LIMIT_REACHED);
        }

        if (Boolean.TRUE.equals(localOverMap.get(goodsId))) {
            return Result.error(CodeMsg.SECKILL_OVER);
        }

        long stock = redisService.decr(GoodsKey.getGoodsStock, "" + goodsId);
        if (stock < 0) {
            reloadGoodsStock(goodsId);
            long stock2 = redisService.decr(GoodsKey.getGoodsStock, "" + goodsId);
            if(stock2 < 0){
                localOverMap.put(goodsId, true);
                setGoodsOver(goodsId);
                return Result.error(CodeMsg.SECKILL_OVER);
            }
        }

        SeckillMessage message = new SeckillMessage();
        String requestId = UUIDUtil.uuid();
        message.setUser(user);
        message.setGoodsId(goodsId);
        message.setRequestId(requestId);
        sender.sendSeckillMessage(message);
        return Result.success(requestId);//排队中
    }

    private void reloadGoodsStock(long goodsId) {
        GoodsDto goods = goodsService.getGoodsDtoByGoodsId(goodsId);
        if (goods == null) {
            return;
        }

        redisService.set(GoodsKey.getGoodsStock, "" + goodsId, goods.getStockCount());
        localOverMap.remove(goodsId);
    }

    //秒杀成功后先创建未支付订单，库存名额已经由Redis预减完成预占
    public OrderInfo seckill(User user, long goodsId, String requestId){
        SeckillOrder cachedOrder = orderService.getOrderByRequestIdFromCache(requestId);
        if (cachedOrder != null) {
            sendOrderTimeoutMessage(cachedOrder.getOrderId(), cachedOrder.getGoodsId());
            return null;
        }

        GoodsDto goods = goodsService.getGoodsDtoByGoodsId(goodsId);
        if (goods == null) {
            return null;
        }

        OrderInfo order = orderService.createOrder(user, goods, requestId);
        sendOrderTimeoutMessage(order.getId(), goodsId);
        return order;
    }

    public void closeTimeoutOrder(long orderId, long goodsId) {
        OrderInfo order = orderService.getOrderById(orderId);
        if (order == null || order.getStatus() == null) {
            return;
        }
        if (order.getStatus() == OrderInfo.STATUS_PAID) {
            return;
        }
        if (order.getStatus() != OrderInfo.STATUS_UNPAID) {
            return;
        }

        boolean closed = orderService.closeUnpaidOrder(orderId);
        if (closed) {
            Long releaseGoodsId = order.getGoodsId() == null ? goodsId : order.getGoodsId();
            releaseReservedStock(releaseGoodsId);
        }
    }

    public long getSeckillResult(String requestId, long goodsId){
        SeckillOrder order = orderService.getOrderByRequestId(requestId);
        if (order != null){
            return order.getOrderId();
        }else{
            boolean isOver = getGoodsOver(goodsId);
            if(isOver) {
                return -1;
            }else {
                return 0;
            }
        }
    }

    private void setGoodsOver(Long goodsId) {
        redisService.set(SeckillKey.isGoodsOver, ""+goodsId, true);
    }

    private void clearGoodsOver(Long goodsId) {
        redisService.delete(SeckillKey.isGoodsOver, "" + goodsId);
    }

    private boolean getGoodsOver(long goodsId) {
        return redisService.exists(SeckillKey.isGoodsOver, ""+goodsId);
    }

    private void sendOrderTimeoutMessage(Long orderId, Long goodsId) {
        if (orderId == null || goodsId == null) {
            return;
        }
        OrderTimeoutMessage message = new OrderTimeoutMessage();
        message.setOrderId(orderId);
        message.setGoodsId(goodsId);
        sender.sendOrderTimeoutMessage(message);
    }

    private void releaseReservedStock(Long goodsId) {
        if (goodsId == null) {
            return;
        }
        redisService.incr(GoodsKey.getGoodsStock, "" + goodsId);
        localOverMap.remove(goodsId);
        clearGoodsOver(goodsId);
    }
}
