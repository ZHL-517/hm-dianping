package com.hmdp.utils;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static com.hmdp.utils.RedisConstants.CACHE_NULL_TTL;

/**
 * @author 赵惠琳
 */
@Component
@Slf4j
public class CacheClient {
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);
    /**
     * 添加元素到redis，设置TTL
     * @param key
     * @param value
     * @param time
     * @param unit
     */
    public void set(String key, Object value, Long time, TimeUnit unit){
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value),time,unit);
    }

    /**
     * 添加元素到redis，设置逻辑过期时间
     * @param key
     * @param key
     * @param value
     * @param time
     * @param unit
     */
    public void setWithLogicalExpire(String key, Object value, Long time, TimeUnit unit){
        //设置逻辑过期
        RedisData redisData = new RedisData();
        redisData.setData(value);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(redisData));
    }

    /**
     * 缓存穿透
     * @param keyPrefix
     * @param id
     * @param type
     * @return
     * @param <R>
     * @param <ID>
     */
    public <R,ID> R queryWithPassThrough(String keyPrefix, ID id, Class<R> type, Function<ID,R> dbFallback,Long time, TimeUnit unit){
        //1.拼接redis的key
        String key = keyPrefix+id;
        //2.根据id查询redis缓存
        String jsonStr = stringRedisTemplate.opsForValue().get(key);
        //3.判断缓存是否存在
        if (StrUtil.isNotBlank(jsonStr)) {
            //3.1缓存不为空，返回redis缓存中的内容
            return JSONUtil.toBean(jsonStr,type);
        }
        //3.2缓存为空
        if (jsonStr!=null){
            return null;
        }
        //3.3缓存不存在，根据id查询数据库
        R r = dbFallback.apply(id);
        //4.判断数据库中是否存在
        if (r==null) {
            //4.1 不存在，把这个key的返回值设为空返回，设置过期时间
            stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL, TimeUnit.MINUTES);
            return null;
        }
        //4.2数据库中存在，写入reids
        this.set(key,r,time,unit);
        //5.返回数据
        return r;
        }

    /**
     * 逻辑过去解决缓存击穿
     * @param keyPrefix
     * @param id
     * @param type
     * @param dbFallback
     * @param time
     * @param unit
     * @return
     * @param <R>
     * @param <ID>
     */
    public <R,ID> R queryWithLogical(String keyPrefix, ID id, Class<R> type, Function<ID,R> dbFallback,Long time, TimeUnit unit) {
        //1.拼接redis的key
        String key = keyPrefix + id;
        //2.根据id查询redis缓存
        String json = stringRedisTemplate.opsForValue().get(key);
        //3.判断缓存是否存在
        if (StrUtil.isBlank(json)) {
            //3.1不存在：直接返回
            return null;
        }
        //3.1存在：判断是否过期
        RedisData redisData = JSONUtil.toBean(json, RedisData.class);
        LocalDateTime expireTime = redisData.getExpireTime();
        R r = JSONUtil.toBean((JSONObject) redisData.getData(), type);
        if (LocalDateTime.now().isBefore(expireTime)) {
            //3.1.1没过期：返回缓存中的内容
            return r;
        }
        //3.1.2过期了：需要重建缓存
        //获取互斥锁、
        boolean isLock = tryLock(key);
        //获取互斥锁是否成功
        if (isLock) {
            //成功：开启新线程，实现缓存重建
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                        try {
                            //查询数据库
                            R r1 = dbFallback.apply(id);
                            setWithLogicalExpire(key, r1, time, unit);
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        } finally {
                            unLock(key);
                        }
                    }
            );
        }
        return r;
    }

    /**
     * 获取锁
     * @param key
     * @return
     */
    private boolean tryLock(String key){
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(flag);

    }

    /**
     * 释放锁
     * @param key
     */
    private void unLock(String key){
        stringRedisTemplate.delete(key);
    }
}
