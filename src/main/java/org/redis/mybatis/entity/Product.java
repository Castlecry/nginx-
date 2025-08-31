package org.redis.mybatis.entity;

import lombok.Data;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class Product {
    private Long id;
    private String name;
    private double price;
    private String description;
    // 新增字段
    private int stock; // 库存数量
    private int version; // 版本号，用于乐观锁
}