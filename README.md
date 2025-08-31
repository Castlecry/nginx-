## 项目简介
这是一个基于Spring Boot的商品管理系统后端实现，具备负载感知能力和动态数据源切换功能。系统集成了Redis主从架构实现缓存优化，并采用Redis分布式锁+MySQL乐观锁的双层机制确保库存扣减的并发安全性。

## 技术栈
- 框架 ：Spring Boot 3.3.3
- ORM ：MyBatis 3.0.3
- 数据库 ：MySQL
- 缓存 ：Redis（主从架构）
- 构建工具 ：Maven
- 编程语言 ：Java 21
- 工具类库 ：Lombok
## 核心功能
1. 1.
   商品管理 ：新增、查询、更新、删除商品信息
2. 2.
   分页查询 ：支持按页码和页面大小进行商品列表分页查询
3. 3.
   库存管理 ：安全的库存扣减功能，防止超卖
4. 4.
   负载感知 ：系统自动监控负载状态，支持动态数据源切换
5. 5.
   缓存优化 ：Redis主从架构实现读写分离和数据缓存
## 快速开始
### 环境要求
- JDK 21
- Maven 3.6+
- MySQL 5.7+
- Redis（主从配置，端口6380和6381）
### 配置修改
1. 1.
   修改 application.properties 文件中的数据库配置：
```
spring.datasource.url=jdbc:mysql://
localhost:3306/dmynignx?
useUnicode=true&
characterEncoding=utf8&
serverTimezone=Asia/Shanghai&
useSSL=false&
allowPublicKeyRetrieval=true
spring.datasource.username=root
spring.datasource.password=123456
```
2. 1.
   修改Redis配置（如果需要）：
```
# Redis master
spring.data.redis.master.
host=localhost
spring.data.redis.master.port=6380
spring.data.redis.master.
password=123456

# Redis slave
spring.data.redis.slave.
host=localhost
spring.data.redis.slave.port=6381
spring.data.redis.slave.
password=123456
```
### 启动项目
使用Maven命令启动：

```
mvn spring-boot:run
```
系统将在 http://localhost:8080/ 启动，API路径前缀为 /api 。

## API文档
### 系统负载监控
- 获取系统负载状态
  - 请求方式：GET
  - 请求地址：/getLoadStatus
  - 响应格式：
    ```
    {
      "loadStatus": "normal|high",
      "cpuLoad": 0.35,
      "memoryUsage": 0.45,
      "qps": 200,
      "reason": "CPU负载过高(0.75)"
    }
    ```
### 商品管理接口
- 获取商品详情
  
  - 请求方式：GET
  - 请求地址：/api/products/{id}
  - 请求头：X-Data-Source（可选值：redis/mysql）
  - 响应格式：
    ```
    {
      "id": 1,
      "name": "商品名称",
      "price": 99.99,
      "description": "商品描述",
      "stock": 100,
      "version": 1
    }
    ```
- 创建商品
  
  - 请求方式：POST
  - 请求地址：/api/products
  - 请求体：
    ```
    {
      "name": "商品名称",
      "price": 99.99,
      "description": "商品描述",
      "stock": 100
    }
    ```
  - 响应格式：同获取商品详情
- 更新商品
  
  - 请求方式：PUT
  - 请求地址：/api/products/{id}
  - 请求体：同创建商品
  - 响应格式：同获取商品详情
- 删除商品
  
  - 请求方式：DELETE
  - 请求地址：/api/products/{id}
  - 响应状态：204（成功）/404（未找到）
- 分页查询商品列表
  
  - 请求方式：GET
  - 请求地址：/api/products?page=1&size=10
  - 请求头：X-Data-Source（可选值：redis/mysql）
  - 响应格式：
    ```
    {
      "data": [商品列表...],
      "total": 100,
      "page": 1,
      "size": 10,
      "totalPages": 10
    }
    ```
- 扣减商品库存
  
  - 请求方式：POST
  - 请求地址：/api/products/{id}/stock
  - 请求体：
    ```
    {
      "reduceNum": 5
    }
    ```
  - 响应格式：
    ```
    {
      "success": true,
      "message": "库存扣减成功"
    }
    ```
## 项目结构
```
src/main/java/org/redis/mybatis/
├── Controller/           # 控制器
层，处理HTTP请求
│   ├── ProductController.java  # 商
品管理接口
│   └── SystemController.java   # 系
统监控接口
├── Service/              # 业务逻辑
层
│   └── ProductService.java     # 商
品相关业务逻辑
├── mapper/               # MyBatis
映射器
│   └── ProductMapper.java      # 商
品数据访问接口
├── entity/               # 实体类
│   └── Product.java            # 商
品实体
├── config/               # 配置类
│   ├── RedisConfig.java        # 
Redis配置
│   ├── WebConfig.java          # 
Web配置
│   ├── DataInitializer.java    # 数
据初始化
│   ├── RedisMasterProperties.java  
# Redis主库配置
│   └── RedisSlaveProperties.java   
# Redis从库配置
└── MybatisApplication.java     # 应
用入口
```
## 负载感知机制
系统通过 SystemController 提供的 /getLoadStatus 接口监控当前系统负载，判断依据包括：

- CPU负载 ：超过50%（可配置）
- 内存使用率 ：超过60%（可配置）
- QPS ：超过500（可配置）
当任一指标超过阈值时，系统会返回高负载状态，前端或Nginx可据此决定数据源切换策略。

## 缓存策略
1. 1.
   数据预热 ：应用启动时自动从数据库加载所有商品数据到Redis缓存
2. 2.
   缓存过期 ：Redis缓存设置20分钟过期时间
3. 3.
   缓存更新 ：写操作（新增/更新/删除）后同步更新或删除缓存
4. 4.
   主从分离 ：读操作优先从Redis从库读取，写操作通过主库执行
## 库存并发安全
系统采用双层机制确保库存扣减的并发安全性：

1. 1.
   Redis分布式锁 ：在执行业务逻辑前获取分布式锁，避免并发请求
2. 2.
   MySQL乐观锁 ：使用版本号字段（version）实现乐观锁，确保数据一致性
## 常见问题与解决方案
1. 1.
   中文乱码问题
   
   - 确保 application.properties 中配置了正确的编码设置
   - 检查Redis序列化配置是否正确处理UTF-8编码
2. 2.
   Redis连接问题
   
   - 确认Redis服务器是否正常运行
   - 检查主从复制是否配置正确
3. 3.
   负载状态不准确
   
   - 根据实际环境调整 SystemController 中的负载阈值参数
## 开发建议
1. 1.
   在开发环境中，可开启MyBatis SQL日志以便调试：
   
   ```
   logging.level.org.redis.mybatis.
   mapper=DEBUG
   ```
2. 2.
   测试高并发场景时，建议使用压测工具（如JMeter）模拟多用户请求
3. 3.
   如需扩展功能，可参考现有代码结构，保持分层设计原则