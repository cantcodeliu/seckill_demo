package com.jesper.seckill.service;

import com.alibaba.fastjson.JSON;
import com.jesper.seckill.dto.GoodsDto;
import com.jesper.seckill.entity.SeckillGoods;
import com.jesper.seckill.mapper.GoodsMapper;
import com.jesper.seckill.redis.GoodsKey;
import com.jesper.seckill.redis.RedisService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Created by jiangyunxiong on 2018/5/22.
 */
@Service
public class GoodsService {

    //乐观锁冲突最大重试次数
    private static final int DEFAULT_MAX_RETRIES = 5;

    //商品列表缓存击穿保护锁，避免缓存失效时大量请求同时查库
    private final ReentrantLock listLock = new ReentrantLock();

    //商品详情按商品id加锁，避免不同商品详情查询互相阻塞
    private final ConcurrentHashMap<Long, ReentrantLock> detailLockMap = new ConcurrentHashMap<Long, ReentrantLock>();

    @Autowired
    GoodsMapper goodsMapper;

    @Autowired
    RedisService redisService;

    private ReentrantLock getDetailLock(long goodsId) {
        ReentrantLock lock = detailLockMap.get(goodsId);
        if (lock == null) {
            ReentrantLock newLock = new ReentrantLock();
            ReentrantLock oldLock = detailLockMap.putIfAbsent(goodsId, newLock);
            lock = oldLock == null ? newLock : oldLock;
        }
        return lock;
    }

    /**
     * 查询商品列表DTO。
     * 先读Redis，未命中后加锁并再次读Redis，仍未命中才查数据库并写入DTO缓存。
     *
     * @return
     */
    public List<GoodsDto> listGoodsDto() {
        List<GoodsDto> goodsDtoList = getGoodsListFromRedis();
        if (goodsDtoList != null) {
            return goodsDtoList;
        }

        listLock.lock();
        try {
            //双重检查：拿到锁后再次读取缓存，避免重复查询数据库
            goodsDtoList = getGoodsListFromRedis();
            if (goodsDtoList != null) {
                return goodsDtoList;
            }

            goodsDtoList = goodsMapper.listGoodsDto();
            if (goodsDtoList != null) {
                redisService.set(GoodsKey.getGoodsList, "", JSON.toJSONString(goodsDtoList));
            }
            return goodsDtoList;
        } finally {
            listLock.unlock();
        }
    }

    public List<GoodsDto> listGoodsDtoWithCurrentStock() {
        List<GoodsDto> goodsDtoList = listGoodsDto();
        if (goodsDtoList == null) {
            return null;
        }
        for (GoodsDto goodsDto : goodsDtoList) {
            fillCurrentStock(goodsDto);
        }
        return goodsDtoList;
    }

    /**
     * 根据id查询指定商品DTO。
     * 先读Redis，未命中后按商品id加锁并再次读Redis，仍未命中才查数据库并写入DTO缓存。
     *
     * @return
     */
    public GoodsDto getGoodsDtoByGoodsId(long goodsId) {
        GoodsDto goodsDto = redisService.get(GoodsKey.getGoodsDetail, "" + goodsId, GoodsDto.class);
        if (goodsDto != null) {
            return goodsDto;
        }

        ReentrantLock lock = getDetailLock(goodsId);
        lock.lock();
        try {
            //双重检查：拿到锁后再次读取缓存，避免重复查询数据库
            goodsDto = redisService.get(GoodsKey.getGoodsDetail, "" + goodsId, GoodsDto.class);
            if (goodsDto != null) {
                return goodsDto;
            }

            goodsDto = goodsMapper.getGoodsDtoByGoodsId(goodsId);
            if (goodsDto != null) {
                redisService.set(GoodsKey.getGoodsDetail, "" + goodsId, goodsDto);
            }
            return goodsDto;
        } finally {
            lock.unlock();
        }
    }

    public GoodsDto getGoodsDtoByGoodsIdWithCurrentStock(long goodsId) {
        GoodsDto goodsDto = getGoodsDtoByGoodsId(goodsId);
        fillCurrentStock(goodsDto);
        return goodsDto;
    }

    public void clearGoodsCache(long goodsId) {
        redisService.delete(GoodsKey.getGoodsDetail, "" + goodsId);
        redisService.delete(GoodsKey.getGoodsList, "");
    }

    private List<GoodsDto> getGoodsListFromRedis() {
        String goodsListJson = redisService.get(GoodsKey.getGoodsList, "", String.class);
        if (goodsListJson == null || goodsListJson.length() == 0) {
            return null;
        }
        return JSON.parseArray(goodsListJson, GoodsDto.class);
    }

    private void fillCurrentStock(GoodsDto goodsDto) {
        if (goodsDto == null || goodsDto.getId() == null) {
            return;
        }
        Integer currentStock = redisService.get(GoodsKey.getGoodsStock, "" + goodsDto.getId(), Integer.class);
        if (currentStock != null) {
            goodsDto.setStockCount(currentStock);
        }
    }

    /**
     * 减少库存，每次减一
     *
     * @return
     */
    public boolean reduceStock(GoodsDto goods) {
        int numAttempts = 0;
        int ret = 0;
        SeckillGoods sg = new SeckillGoods();
        sg.setGoodsId(goods.getId());
        sg.setVersion(goods.getVersion());
        do {
            numAttempts++;
            try {
                sg.setVersion(goodsMapper.getVersionByGoodsId(goods.getId()));
                ret = goodsMapper.reduceStockByVersion(sg);
            } catch (Exception e) {
                e.printStackTrace();
            }
            if (ret != 0)
                break;
        } while (numAttempts < DEFAULT_MAX_RETRIES);

        return ret > 0;
    }
}
