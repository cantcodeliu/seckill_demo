package com.jesper.seckill.redis;

public class GoodsKey extends BasePrefix {

    private GoodsKey(int expireSeconds, String prefix) {
        super(expireSeconds, prefix);
    }

    //这里缓存的是GoodsDto数据，不再缓存Controller渲染后的HTML
    public static GoodsKey getGoodsList = new GoodsKey(60, "gdl");
    public static GoodsKey getGoodsDetail = new GoodsKey(60, "gdd");
    public static GoodsKey getGoodsStock = new GoodsKey(0, "gs");
}
