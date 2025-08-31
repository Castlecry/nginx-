package org.redis.mybatis.Service;

import org.redis.mybatis.entity.Product;
import org.redis.mybatis.mapper.ProductMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class ProductService {

    @Autowired
    @Qualifier("masterRedisTemplate")
    private RedisTemplate<String, Object> masterRedisTemplate;

    @Autowired
    @Qualifier("slaveRedisTemplate")
    private RedisTemplate<String, Object> slaveRedisTemplate;

    @Autowired
    private ProductMapper productMapper;

    private static final String PRODUCT_KEY_PREFIX = "product:";
    private static final long CACHE_EXPIRE_MINUTES = 20; // 缓存过期时间设置为20分钟

    /**
     * 业务方法：从 Redis 读取数据并重置过期时间
     */
    public Product getProductFromRedis(Long id) {
        String key = PRODUCT_KEY_PREFIX + id;
        Product product = (Product) slaveRedisTemplate.opsForValue().get(key);
        
        // 如果数据存在，则重置过期时间
        if (product != null) {
            // 使用主库重置过期时间，因为写操作应该在主库上执行
            masterRedisTemplate.expire(key, CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES);
            System.out.println("已重置Redis缓存过期时间: " + key);
        }
        
        return product;
    }

    /**
     * 业务方法：从数据库读取数据并写入缓存
     */
    public Product getProductFromDb(Long id) {
        // 1. 调用 Mapper 方法从数据库读取
        Product product = productMapper.findById(id);

        // 2. 读取到数据后，将其写入 Redis 缓存并设置20分钟过期时间
        if (product != null) {
            masterRedisTemplate.opsForValue().set(PRODUCT_KEY_PREFIX + id, product, CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES);
        }
        return product;
    }

    /**
     * 业务方法：创建新产品
     */
    public Product createProduct(Product product) {
        // 1. 调用 Mapper 方法将数据写入主数据库
        productMapper.insert(product);
        
        // 2. 成功后，将数据写入 Redis 缓存并设置20分钟过期时间
        masterRedisTemplate.opsForValue().set(PRODUCT_KEY_PREFIX + product.getId(), product, CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES);

        // 3. 返回带有 ID 的完整 product 对象
        return product;
    }

    /**
     * 更新产品信息
     */
    public Product updateProduct(Product product) {
        // 1. 调用 Mapper 方法更新数据库
        productMapper.update(product);
        
        // 2. 删除 Redis 中的旧缓存
        String key = PRODUCT_KEY_PREFIX + product.getId();
        masterRedisTemplate.delete(key);
        System.out.println("已删除Redis缓存: " + key);
        
        // 3. 重新写入缓存
        masterRedisTemplate.opsForValue().set(key, product, CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES);
        
        return product;
    }

    /**
     * 删除产品
     */
    public boolean deleteProduct(Long id) {
        // 1. 调用 Mapper 方法删除数据库
        int result = productMapper.delete(id);
        
        if (result > 0) {
            // 2. 删除 Redis 中的缓存
            String key = PRODUCT_KEY_PREFIX + id;
            masterRedisTemplate.delete(key);
            System.out.println("已删除Redis缓存: " + key);
            return true;
        }
        
        return false;
    }

    /**
     * 分页查询商品列表
     */
    public List<Product> findProductsByPage(int page, int size) {
        int offset = (page - 1) * size;
        return productMapper.findByPage(offset, size);
    }

    /**
     * 查询商品总数
     */
    public long countProducts() {
        return productMapper.countAll();
    }

    /**
     * 扣减商品库存（带分布式锁和乐观锁）
     */
    public boolean reduceStock(Long id, int reduceNum) {
        String lockKey = "lock:product:stock:" + id;
        String lockValue = UUID.randomUUID().toString();
        
        try {
            // 1. 获取Redis分布式锁
            Boolean locked = masterRedisTemplate.opsForValue().setIfAbsent(lockKey, lockValue, 30, TimeUnit.SECONDS);
            if (!locked) {
                System.out.println("获取分布式锁失败，产品ID: " + id);
                return false;
            }
            
            // 2. 查询当前库存和版本号
            Map<String, Object> stockInfo = productMapper.findStockAndVersion(id);
            if (stockInfo == null) {
                System.out.println("产品不存在，产品ID: " + id);
                return false;
            }
            
            int currentStock = (int) stockInfo.get("stock");
            int currentVersion = (int) stockInfo.get("version");
            
            if (currentStock < reduceNum) {
                System.out.println("库存不足，当前库存: " + currentStock + ", 需求: " + reduceNum);
                return false;
            }
            
            // 3. 执行乐观锁更新
            int result = productMapper.updateStockByVersion(id, reduceNum, currentVersion);
            
            if (result > 0) {
                // 4. 更新成功，删除缓存
                String productKey = PRODUCT_KEY_PREFIX + id;
                masterRedisTemplate.delete(productKey);
                System.out.println("库存扣减成功，产品ID: " + id + ", 扣减数量: " + reduceNum);
                return true;
            } else {
                System.out.println("库存扣减失败，可能存在并发冲突，产品ID: " + id);
                return false;
            }
            
        } finally {
            // 5. 释放分布式锁
            String script = "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end";
            masterRedisTemplate.execute(new DefaultRedisScript<>(script, Long.class), Collections.singletonList(lockKey), lockValue);
        }
    }
}