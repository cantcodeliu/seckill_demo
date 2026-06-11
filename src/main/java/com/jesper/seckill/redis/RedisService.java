package com.jesper.seckill.redis;

import com.jesper.seckill.util.BeanUtil;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;


/**
 * redis服务
 */
@Service
public class RedisService {


    @Autowired
    StringRedisTemplate stringRedisTemplate;

    /**
     * 从redis连接池获取redis实例
     */
    public <T> T get(KeyPrefix prefix, String key, Class<T> clazz) {
        String realKey = prefix.getPrefix() + key;
        String target = stringRedisTemplate.opsForValue().get(realKey);
        return BeanUtil.stringToBean(target,clazz);


    }

    /**
     * 存储对象
     */
    public <T> Boolean set(KeyPrefix prefix, String key, T value) {

        String str = BeanUtil.beanToString(value);
        if (str == null || str.length() <= 0) {
                return false;
        }
        String realKey = prefix.getPrefix() + key;
        int seconds = prefix.expireSeconds();//获取过期时间
        if (seconds <= 0) {
            stringRedisTemplate.opsForValue().set(realKey, str);
        } else {
            stringRedisTemplate.opsForValue().set(realKey, str, seconds, TimeUnit.SECONDS);
        }

        return true;


    }

    /**
     * 删除
     */
    public boolean delete(KeyPrefix prefix, String key) {

            String realKey = prefix.getPrefix() + key;
            boolean existed = stringRedisTemplate.hasKey(realKey);
            if(existed) {
                stringRedisTemplate.delete(realKey);
            }
            return existed;
    }

    /**
     * 判断key是否存在
     */
    public <T> boolean exists(KeyPrefix prefix, String key) {
        String realKey = prefix.getPrefix() + key;
        return stringRedisTemplate.hasKey(realKey);

    }

    /**
     * 增加值
     * Redis Incr 命令将 key 中储存的数字值增一。    如果 key 不存在，那么 key 的值会先被初始化为 0 ，然后再执行 INCR 操作
     */
    public <T> Long incr(KeyPrefix prefix, String key) {
            String realKey = prefix.getPrefix() + key;
            return stringRedisTemplate.opsForValue().increment(realKey,1);
    }

    /**
     * 减少值
     */
    public <T> Long decr(KeyPrefix prefix, String key) {
        String realKey = prefix.getPrefix() + key;
        return stringRedisTemplate.opsForValue().increment(realKey,-1);
    }

}
