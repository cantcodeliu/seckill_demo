package com.jesper.seckill.vo;

/**
 * Created by jiangyunxiong on 2018/5/28.
 */
public class OrderDetailVo {
    private GoodsVo goods;
    private OrderVo order;
    public GoodsVo getGoods() {
        return goods;
    }
    public void setGoods(GoodsVo goods) {
        this.goods = goods;
    }
    public OrderVo getOrder() {
        return order;
    }
    public void setOrder(OrderVo order) {
        this.order = order;
    }
}
