package com.jesper.seckill.service;

import com.jesper.seckill.entity.OrderInfo;
import com.jesper.seckill.entity.SeckillOrder;
import com.jesper.seckill.entity.User;
import com.jesper.seckill.dto.GoodsDto;
import com.jesper.seckill.mapper.OrderMapper;
import com.jesper.seckill.redis.OrderKey;
import com.jesper.seckill.redis.RedisService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

/**
 * Created by jiangyunxiong on 2018/5/23.
 */
@Service
public class OrderService {

    @Autowired
    OrderMapper orderMapper;

    @Autowired
    RedisService redisService;

    @Autowired
    GoodsService goodsService;

    public SeckillOrder getOrderByRequestId(String requestId) {
        SeckillOrder order = getOrderByRequestIdFromCache(requestId);
        if (order != null) {
            return order;
        }
        order = orderMapper.getOrderByRequestId(requestId);
        if (order != null) {
            redisService.set(OrderKey.getSeckillOrderByRequestId, requestId, order);
        }
        return order;
    }

    public SeckillOrder getOrderByRequestIdFromCache(String requestId) {
        return redisService.get(OrderKey.getSeckillOrderByRequestId, requestId, SeckillOrder.class);
    }

    public OrderInfo getOrderById(long orderId) {
        return orderMapper.getOrderById(orderId);
    }

    @Transactional
    public OrderInfo payOrder(User user, long orderId) {
        OrderInfo order = orderMapper.getOrderById(orderId);
        if (order == null || !order.getUserId().equals(user.getId())) {
            return null;
        }
        if (order.getStatus() != null && order.getStatus() == OrderInfo.STATUS_PAID) {
            return order;
        }
        if (order.getStatus() == null || order.getStatus() != OrderInfo.STATUS_UNPAID) {
            return null;
        }

        int updated = orderMapper.payOrder(orderId, user.getId(), new Date());
        if (updated <= 0) {
            return null;
        }

        GoodsDto goods = goodsService.getGoodsDtoByGoodsId(order.getGoodsId());
        if (goods == null) {
            throw new RuntimeException("goods not found");
        }
        boolean stockReduced = goodsService.reduceStock(goods);
        if (!stockReduced) {
            throw new RuntimeException("stock reduce failed");
        }
        goodsService.clearGoodsCache(order.getGoodsId());
        return orderMapper.getOrderById(orderId);
    }

    @Transactional
    public boolean closeUnpaidOrder(long orderId) {
        return orderMapper.closeUnpaidOrder(orderId) > 0;
    }

    /**
     * 因为要同时分别在订单详情表和秒杀订单表都新增一条数据，所以要保证两个操作是一个事物
     */
    @Transactional
    public OrderInfo createOrder(User user, GoodsDto goods, String requestId) {
        OrderInfo orderInfo = new OrderInfo();
        orderInfo.setCreateDate(new Date());
        orderInfo.setDeliveryAddrId(0L);
        orderInfo.setGoodsCount(1);
        orderInfo.setGoodsId(goods.getId());
        orderInfo.setGoodsName(goods.getGoodsName());
        orderInfo.setGoodsPrice(goods.getGoodsPrice());
        orderInfo.setOrderChannel(1);
        orderInfo.setStatus(OrderInfo.STATUS_UNPAID);
        orderInfo.setUserId(user.getId());
        orderMapper.insert(orderInfo);

        SeckillOrder seckillOrder = new SeckillOrder();
        seckillOrder.setGoodsId(goods.getId());
        seckillOrder.setOrderId(orderInfo.getId());
        seckillOrder.setUserId(user.getId());
        seckillOrder.setRequestId(requestId);
        orderMapper.insertSeckillOrder(seckillOrder);

        redisService.set(OrderKey.getSeckillOrderByRequestId, requestId, seckillOrder);

        return orderInfo;
    }


}
