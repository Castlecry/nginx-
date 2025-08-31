一、测试用小型项目（验证基础链路）
项目名称：简易商品查询系统
核心功能：仅包含「根据 ID 查询商品」和「新增商品」两个接口，用于验证 Nginx、Redis 主从、MySQL、MyBatis 的协同工作。

测试流程设计：

1.新增商品：通过POST /api/products接口添加商品，验证：
MyBatis 能否正常操作 MySQL 写入数据
Redis 主库能否同步接收写入（主从复制是否生效）
2.查询商品：
发送带X-Data-Source:redis的请求头，验证 Redis 从库能否返回缓存数据
发送带X-Data-Source:mysql的请求头，验证 MySQL 直查及缓存更新逻辑
通过 Nginx 访问http://localhost/api/products/{id}，验证反向代理是否生效


二、负载感知商品管理系统后端开发规划
一、项目核心目标与技术栈定位
本项目基于已验证的 Nginx + Redis 主从 + MySQL + MyBatis 基础链路，构建负载感知动态数据源切换的商品管理系统，核心目标如下：

1.低负载场景：优先从 Redis 从库读取数据，最大程度减轻 MySQL 压力；
2.高负载场景：自动切换至 MySQL 直查，避免缓存一致性问题影响核心业务流程；
3.全链路保障：在商品操作（尤其是库存扣减）中，兼顾性能、并发安全与数据一致性。
二、核心模块开发任务
（一）负载感知模块：实现动态数据源切换
该模块是项目核心，需联动 Nginx 与后端服务，完成 “负载采集 - 状态判断 - 动态转发” 全流程，具体开发任务如下：
1. 后端负载采集接口开发（SystemController）
接口定义：提供 GET /getLoadStatus 接口，返回当前系统负载状态（low/high）；
负载指标采集：
CPU 使用率：通过 java.lang.management.OperatingSystemMXBean 采集系统 CPU 核心数、当前使用率，设定阈值（如 CPU 使用率 > 70% 判定为高负载）；
内存使用率：采集 JVM 堆内存使用情况（已用内存 / 最大内存），设定阈值（如内存使用率 > 80% 判定为高负载）；
QPS 统计：基于 Spring AOP 拦截 /api/products/* 接口请求，统计 1 分钟内平均 QPS，设定阈值（如 QPS > 500 判定为高负载）；
状态判定逻辑：满足任一指标阈值即判定为 “高负载（high）”，否则为 “低负载（low）”，返回纯文本结果（便于 Nginx Lua 脚本解析）。
2. 配合 Nginx 完成动态转发配置
提供 Nginx 配置支持：基于项目设计的 nginx.conf 模板，指导运维层配置，核心逻辑如下：
nginx

location /api/products {
    set $data_source "mysql"; # 默认数据源为 MySQL，保证高负载时兜底
    # 调用后端 /getLoadStatus 接口动态判断负载
    access_by_lua_block {
        local res = ngx.location.capture("/getLoadStatus")
        # 若负载接口返回 200 且状态为 low，切换数据源为 Redis
        if res.status == 200 and res.body == "low" then
            ngx.var.data_source = "redis"
        end
    }
    # 向后端 SpringBoot 服务传递数据源标识请求头
    proxy_set_header X-Data-Source $data_source;
    proxy_pass http://backend_server; # 指向后端服务集群（如 8080 端口）}

验证要求：后端需接收 X-Data-Source 请求头，后续所有商品读操作需根据该头决定数据源（Redis 从库 / MySQL）。
3. 数据源路由逻辑开发（核心）
定义数据源路由切面：基于 Spring 的 AbstractRoutingDataSource 实现动态数据源切换，核心逻辑：
i.通过 RequestContextHolder 获取当前请求的 X-Data-Source 头；
ii.若头为 redis：路由至 Redis 从库（配置 Redis 从库地址 6381，禁止从库写操作）；
iii.若头为 mysql：路由至 MySQL 数据源；
切面生效范围：仅对商品 “读操作” 生效（如分页查询商品列表、根据 ID 查询商品），“写操作”（新增 / 编辑 / 删除 / 库存扣减）强制走 MySQL + Redis 主库。
（二）商品管理模块：完善业务功能与并发安全
基于基础链路的 “新增 / 查询商品” 接口，扩展全量商品管理功能，重点解决库存扣减并发安全问题：
1. 核心接口开发（ProductController + ProductService）
接口类型	接口路径	功能描述	数据源策略	特殊处理
POST	/api/products	新增商品	MySQL + Redis 主库（6380）	新增后删除 Redis 中该商品旧缓存（若存在），避免缓存脏数据
PUT	/api/products/{id}	编辑商品	MySQL + Redis 主库（6380）	同 “新增商品”，主动删除旧缓存
DELETE	/api/products/{id}	删除商品	MySQL + Redis 主库（6380）	删除 MySQL 数据后，同步删除 Redis 主从库中该商品缓存
GET	/api/products	分页查询商品列表	按 X-Data-Source 动态切换	低负载查 Redis 从库，高负载查 MySQL；Redis 缓存以 “分页键（如 page:1:size:10）” 存储
POST	/api/products/{id}/stock	扣减商品库存	MySQL + Redis 主库（6380）	加锁保证并发安全（见下文 “库存并发安全方案”）
2. 库存扣减并发安全方案（核心难点）
需同时避免 “超卖” 和 “性能瓶颈”，采用 “Redis 分布式锁 + MySQL 乐观锁” 双层保障：

第一层：Redis 分布式锁（防并发抢占）：
i.扣减前，通过 Redis 生成分布式锁，锁键为 lock:product:stock:{id}，过期时间 30s（避免死锁）；
ii.若获取锁失败，返回 “当前请求过忙，请重试”（避免线程阻塞）；
iii.若获取锁成功，执行后续库存扣减逻辑，执行完成后释放锁（需处理 “锁过期”“释放别人的锁” 等异常场景，可基于 Redisson 实现）；
第二层：MySQL 乐观锁（防数据不一致）：
i.在商品表（product）中添加 version 字段（版本号）；
ii.扣减库存时，SQL 语句携带版本号条件，确保仅当版本号匹配时才执行扣减：
sql
iii.
UPDATE product SET stock = stock - #{reduceNum}, version = version + 1 WHERE id = #{id} AND stock >= #{reduceNum} AND version = #{currentVersion};
iv.
v.若 SQL 执行影响行数为 0，说明库存不足或数据已被修改，释放 Redis 锁并返回 “库存不足”。
3. MyBatis 映射完善
XML 映射文件：补充编辑、删除、分页查询、库存扣减的 SQL 映射，确保 ProductMapper 接口与 XML 完全关联（如 updateStockByVersion 对应上述乐观锁 SQL）；
分页实现：使用 MyBatis-Plus 分页插件或自定义 RowBounds，确保 MySQL 分页查询（LIMIT）与 Redis 分页缓存键匹配。
（三）缓存优化模块：保障 Redis 高效与安全
基于 Redis 主从架构，优化缓存策略，避免 “缓存穿透”“缓存雪崩” 等问题，具体开发任务：
1. 缓存失效与更新策略
主动失效：新增 / 编辑 / 删除商品时，通过 Redis 主库（6380）主动删除对应缓存（如商品详情缓存键 product:id:{id}、分页列表缓存键 product:page:{page}:{size}），确保缓存与 MySQL 数据一致；
过期时间设置：所有 Redis 缓存键设置合理过期时间（如商品详情缓存 1 小时，分页列表缓存 10 分钟），避免缓存长期占用内存。
2. 缓存预热
实现逻辑：在系统启动类（Application）中，通过 CommandLineRunner 执行预热任务：
i.从 MySQL 查询 “热门商品”（如近 7 天销量前 100 的商品）；
ii.将热门商品数据写入 Redis 主库（6380），自动同步至从库（6381）；
优势：避免系统启动初期大量请求直接穿透到 MySQL，减轻 DB 压力。
3. 缓存穿透防护
空值缓存：当查询不存在的商品 ID 时（如 /api/products/9999），除了返回 404，还需向 Redis 主库写入 “空值缓存”（键 product:id:9999，值 null，过期时间 5 分钟）；
效果：后续相同的无效 ID 查询会直接命中 Redis 空值，不再访问 MySQL，避免恶意请求攻击 DB。
（四）技术链路验证点开发
需配合测试团队，开发或提供以下验证支持，确保全链路正常运行：

1.Nginx 反向代理验证：提供测试地址 http://localhost/api/products/{id}，确保请求能正确转发至后端 SpringBoot 服务（默认 8080 端口），且 X-Data-Source 头传递正常；
2.Redis 主从同步验证：提供接口 POST /api/test/redis/sync（仅测试环境），向 Redis 主库（6380）写入测试数据，验证从库（6381）能自动同步；
3.负载切换验证：配合 JMeter 压测，当 QPS 超过阈值（如 500）时，/getLoadStatus 接口需返回 high，触发 Nginx 自动切换至 MySQL 数据源，需提供日志打印（如 “当前负载 high，切换数据源至 MySQL”）；
4.MyBatis 映射验证：在测试环境开启 MyBatis SQL 日志（logging.level.com.xxx.mapper=debug），确保 XML 中的 SQL 能正确执行，参数绑定无误。
三、开发优先级与依赖关系
1.第一阶段：完成负载感知模块（负载接口 + 数据源路由），确保 Nginx 能正常传递 X-Data-Source 头，后端可动态切换数据源；
2.第二阶段：完善商品管理模块的基础接口（新增 / 编辑 / 删除 / 分页查询），同步开发缓存优化模块（失效、预热、穿透防护）；
3.第三阶段：重点开发库存扣减的并发安全逻辑（Redis 分布式锁 + MySQL 乐观锁），这是核心业务难点，需反复测试；
4.第四阶段：开发验证点支持，配合测试团队完成压测，优化负载阈值（如 CPU、QPS 阈值）。
四、关键技术注意事项
1.Redis 主从配置：确保主库（6380）开启 replicaof no one，从库（6381）配置 replicaof 主库IP 6380，且主库仅允许写操作，从库仅允许读操作（通过 Redis 权限控制）；
2.Nginx Lua 脚本：若运维团队对 Lua 不熟悉，需提供完整的 nginx.conf 配置文件，并标注关键参数（如负载接口地址、阈值调整点）；
3.分布式锁异常处理：使用 Redisson 实现 Redis 分布式锁时，需处理 “锁重入”“锁过期自动续期” 等场景，避免死锁；
4.MySQL 性能优化：高负载场景下，需为商品表的 id（主键）、stock（库存扣减）、create_time（热门商品查询）字段添加索引，减少 SQL 执行时间。

通过以上开发规划，可充分发挥 Nginx 动态转发、Redis 主从读写分离、MySQL 数据持久化的优势，实现 “负载感知、性能优先、数据安全” 的商品管理系统。
