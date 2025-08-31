package org.redis.mybatis.config;

import org.redis.mybatis.entity.Product;
import org.redis.mybatis.mapper.ProductMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class DataInitializer implements ApplicationRunner {

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    @Qualifier("masterRedisTemplate")
    private RedisTemplate<String, Object> masterRedisTemplate;

    private static final String PRODUCT_KEY_PREFIX = "product:";
    private static final String PRODUCT_LIST_KEY = "products:list";
    private static final long CACHE_EXPIRE_MINUTES = 20; // 缓存过期时间设置为20分钟

    @Override
    public void run(ApplicationArguments args) throws Exception {
        System.out.println("开始初始化Redis数据...");
        
        // 查询所有商品
        List<Product> allProducts = productMapper.findAll();
        
        for (Product product : allProducts) {
            masterRedisTemplate.opsForValue().set(
                PRODUCT_KEY_PREFIX + product.getId(), 
                product, 
                CACHE_EXPIRE_MINUTES, 
                TimeUnit.MINUTES
            );
            System.out.println("已加载商品到Redis: " + product.getId() + " - " + product.getName());
        }
        
        System.out.println("Redis数据初始化完成，共加载了 " + allProducts.size() + " 个商品");
    }
}