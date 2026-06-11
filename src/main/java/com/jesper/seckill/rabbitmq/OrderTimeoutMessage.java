package com.jesper.seckill.rabbitmq;

/**
 * 未支付订单超时检查消息。
 */
public class OrderTimeoutMessage {
    private Long orderId;
    private Long goodsId;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Long getGoodsId() {
        return goodsId;
    }

    public void setGoodsId(Long goodsId) {
        this.goodsId = goodsId;
    }
}
