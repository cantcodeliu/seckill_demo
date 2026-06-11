package com.jesper.seckill.vo;

import com.jesper.seckill.entity.OrderInfo;

import java.util.Date;

/**
 * 订单前端展示对象。
 */
public class OrderVo {
    private Long id;
    private Long userId;
    private Long goodsId;
    private Long deliveryAddrId;
    private String goodsName;
    private Integer goodsCount;
    private Double goodsPrice;
    private Integer orderChannel;
    private Integer status;
    private Date createDate;
    private Date payDate;

    public static OrderVo fromEntity(OrderInfo orderInfo) {
        if (orderInfo == null) {
            return null;
        }
        OrderVo vo = new OrderVo();
        vo.setId(orderInfo.getId());
        vo.setUserId(orderInfo.getUserId());
        vo.setGoodsId(orderInfo.getGoodsId());
        vo.setDeliveryAddrId(orderInfo.getDeliveryAddrId());
        vo.setGoodsName(orderInfo.getGoodsName());
        vo.setGoodsCount(orderInfo.getGoodsCount());
        vo.setGoodsPrice(orderInfo.getGoodsPrice());
        vo.setOrderChannel(orderInfo.getOrderChannel());
        vo.setStatus(orderInfo.getStatus());
        vo.setCreateDate(orderInfo.getCreateDate());
        vo.setPayDate(orderInfo.getPayDate());
        return vo;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getGoodsId() {
        return goodsId;
    }

    public void setGoodsId(Long goodsId) {
        this.goodsId = goodsId;
    }

    public Long getDeliveryAddrId() {
        return deliveryAddrId;
    }

    public void setDeliveryAddrId(Long deliveryAddrId) {
        this.deliveryAddrId = deliveryAddrId;
    }

    public String getGoodsName() {
        return goodsName;
    }

    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    public Integer getGoodsCount() {
        return goodsCount;
    }

    public void setGoodsCount(Integer goodsCount) {
        this.goodsCount = goodsCount;
    }

    public Double getGoodsPrice() {
        return goodsPrice;
    }

    public void setGoodsPrice(Double goodsPrice) {
        this.goodsPrice = goodsPrice;
    }

    public Integer getOrderChannel() {
        return orderChannel;
    }

    public void setOrderChannel(Integer orderChannel) {
        this.orderChannel = orderChannel;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public Date getCreateDate() {
        return createDate;
    }

    public void setCreateDate(Date createDate) {
        this.createDate = createDate;
    }

    public Date getPayDate() {
        return payDate;
    }

    public void setPayDate(Date payDate) {
        this.payDate = payDate;
    }
}
