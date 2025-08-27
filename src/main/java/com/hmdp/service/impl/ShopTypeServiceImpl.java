package com.hmdp.service.impl;

import com.alibaba.fastjson.JSON;
import com.hmdp.dto.Result;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;


import static com.hmdp.utils.RedisConstants.CACHE_SHOPTYPE_KEY;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {
@Resource
private StringRedisTemplate stringRedisTemplate;
    @Override
    public Result queryList() {
        //1.在缓存中查询商户类型
        List<String> typeJsonList = stringRedisTemplate.opsForList().range(CACHE_SHOPTYPE_KEY, 0, -1);
        // 2. 判断缓存是否命中（非空且非空列表）
        if (typeJsonList != null && !typeJsonList.isEmpty()) {
            // 3. 缓存命中：将JSON字符串列表转为ShopType实体列表，返回结果
            List<ShopType> shopTypeList = typeJsonList.stream()
                    // 假设用FastJSON反序列化（需导入FastJSON依赖）
                    .map(json -> JSON.parseObject(json, ShopType.class))
                    .collect(Collectors.toList());
            return Result.ok(shopTypeList);
        }

        // 4. 缓存未命中：查询数据库（替换为你的实际DAO查询逻辑）
        List<ShopType> shopTypeList = query().list(); // MyBatis查询所有类型
        // 4.1 数据库中也无数据（极端情况，根据业务返回对应结果）
        if (shopTypeList == null || shopTypeList.isEmpty()) {
            return Result.fail("商户类型列表为空");
        }

        // 5. 数据库查询成功：将实体列表转为JSON字符串列表（适配Redis String序列化）
        List<String> shopTypeJsonList = shopTypeList.stream()
                .map(shopType -> JSON.toJSONString(shopType))
                .collect(Collectors.toList());

        // 6. 写入Redis缓存（List结构，从尾部批量添加，设置过期时间）
        stringRedisTemplate.opsForList().rightPushAll(CACHE_SHOPTYPE_KEY, shopTypeJsonList);

        // 7. 返回数据库查询结果
        return Result.ok(shopTypeList);
    }
}
