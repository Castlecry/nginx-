package org.redis.mybatis.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.redis.mybatis.entity.Product;

import java.util.List;
import java.util.Map;

@Mapper // 告诉 Spring Boot 这是一个 MyBatis Mapper Bean
public interface ProductMapper {

    /**
     * 根据 ID 查询产品
     * @param id 产品ID
     * @return Product
     */
    Product findById(@Param("id") Long id);

    /**
     * 查询所有产品
     */
    List<Product> findAll();

    /**
     * 插入一个新产品
     * @param product 产品对象
     * @return 影响的行数
     */
    int insert(Product product);

    /**
     * 分页查询商品列表
     * @param offset 偏移量
     * @param pageSize 页面大小
     * @return 商品列表
     */
    List<Product> findByPage(@Param("offset") int offset, @Param("pageSize") int pageSize);

    /**
     * 查询商品总数
     * @return 总数
     */
    long countAll();

    /**
     * 更新一个产品
     * @param product 产品对象
     * @return 影响的行数
     */
    int update(Product product);

    /**
     * 删除一个产品
     * @param id 产品ID
     * @return 影响的行数
     */
    int delete(@Param("id") Long id);

    /**
     * 带版本号的库存扣减（乐观锁）
     * @param id 产品ID
     * @param reduceNum 扣减数量
     * @param currentVersion 当前版本号
     * @return 影响的行数
     */
    int updateStockByVersion(@Param("id") Long id, @Param("reduceNum") int reduceNum, @Param("currentVersion") int currentVersion);

    /**
     * 查询商品库存和版本号
     * @param id 产品ID
     * @return 包含stock和version的Map
     */
    Map<String, Object> findStockAndVersion(@Param("id") Long id);
}
