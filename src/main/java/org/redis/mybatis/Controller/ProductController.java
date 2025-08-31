package org.redis.mybatis.Controller;


import org.redis.mybatis.Service.ProductService;
import org.redis.mybatis.entity.Product;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/products") // 处理所有以 /api/products 开头的请求
public class ProductController {

    @Autowired
    private ProductService productService; // 注入业务逻辑服务

    // 新增：注入Redis主从模板
    @Autowired
    @Qualifier("masterRedisTemplate")
    private RedisTemplate<String, Object> masterRedisTemplate;

    @Autowired
    @Qualifier("slaveRedisTemplate")
    private RedisTemplate<String, Object> slaveRedisTemplate;

    /**
     * 根据 ID 获取产品信息 (读操作)
     * 这个方法就是您引用的例子。
     * @param id         从 URL 路径中获取的产品 ID
     * @param dataSource 从 Nginx 转发过来的请求头中获取的数据源指令
     * @return Product
     */
    @GetMapping("/{id}")
    public ResponseEntity<Product> getProductById(
            @PathVariable Long id,
            @RequestHeader("X-Data-Source") String dataSource) {

        System.out.println("收到请求头 X-Data-Source: " + dataSource); // 方便调试

        Product product;
        if ("redis".equals(dataSource)) {
            // 低负载: 调用 Service 层从 Redis 读取数据的方法
            product = productService.getProductFromRedis(id);
        } else {
            // 高负载: 调用 Service 层从数据库读取数据的方法
            product = productService.getProductFromDb(id);
        }

        if (product != null) {
            return ResponseEntity.ok(product);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * 创建一个新产品 (写操作)
     * 写操作总是直接写入数据库和缓存，不需要判断请求头。
     * @param product 从请求体中获取的 JSON 数据
     * @return The created product
     */
    @PostMapping
    public Product createProduct(@RequestBody Product product) {
        return productService.createProduct(product);
    }

    /**
     * 更新产品信息
     */
    @PutMapping("/{id}")
    public ResponseEntity<Product> updateProduct(@PathVariable Long id, @RequestBody Product product) {
        product.setId(id);
        Product updatedProduct = productService.updateProduct(product);
        if (updatedProduct != null) {
            return ResponseEntity.ok(updatedProduct);
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * 删除产品
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProduct(@PathVariable Long id) {
        boolean deleted = productService.deleteProduct(id);
        if (deleted) {
            return ResponseEntity.noContent().build();
        } else {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * 分页查询商品列表
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> getProductsByPage(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestHeader(value = "X-Data-Source", defaultValue = "mysql") String dataSource) {
        
        List<Product> products;
        long total;
        
        if ("redis".equals(dataSource)) {
            // 低负载：尝试从Redis获取分页数据
            String pageKey = "product:page:" + page + ":size:" + size;
            products = (List<Product>) slaveRedisTemplate.opsForValue().get(pageKey);
            
            if (products == null) {
                // Redis中没有，从数据库查询并缓存
                products = productService.findProductsByPage(page, size);
                total = productService.countProducts();
                
                // 缓存分页数据，设置较短的过期时间
                masterRedisTemplate.opsForValue().set(pageKey, products, 10, TimeUnit.MINUTES);
            } else {
                total = productService.countProducts(); // 仍然需要从数据库获取总数
            }
        } else {
            // 高负载：直接从数据库查询
            products = productService.findProductsByPage(page, size);
            total = productService.countProducts();
        }
        
        Map<String, Object> result = new HashMap<>();
        result.put("data", products);
        result.put("total", total);
        result.put("page", page);
        result.put("size", size);
        result.put("totalPages", (int) Math.ceil((double) total / size));
        
        return ResponseEntity.ok(result);
    }

    /**
     * 扣减商品库存
     */
    @PostMapping("/{id}/stock")
    public ResponseEntity<Map<String, Object>> reduceStock(
            @PathVariable Long id,
            @RequestBody Map<String, Integer> request) {
        
        int reduceNum = request.get("reduceNum");
        boolean success = productService.reduceStock(id, reduceNum);
        
        Map<String, Object> result = new HashMap<>();
        if (success) {
            result.put("success", true);
            result.put("message", "库存扣减成功");
            return ResponseEntity.ok(result);
        } else {
            result.put("success", false);
            result.put("message", "库存扣减失败");
            return ResponseEntity.badRequest().body(result);
        }
    }
}