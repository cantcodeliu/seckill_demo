# 秒杀项目详细说明

本文档说明当前 `seckill_demo` 项目的代码结构、运行依赖、核心业务流程、缓存和消息队列设计，以及当前实现中的简化点。

## 1. 项目定位

本项目是一个 Spring Boot 秒杀系统示例，主要用于演示高并发秒杀业务的典型处理方式：

- 使用 Redis 承担热点库存访问。
- 使用本地售罄标记减少无效请求。
- 使用 RabbitMQ 异步创建订单，削峰填谷。
- 使用 `request_id` 唯一约束处理同一消息重复消费。
- 使用订单状态机支持“先预占库存，支付时扣数据库库存”。
- 使用 RabbitMQ 延迟消息处理未支付订单超时释放预占库存。

项目不是完整电商系统，支付、金额扣款、物流、退款、分布式补偿等逻辑都做了简化。

## 2. 技术栈

| 类型 | 技术 |
| --- | --- |
| Web 框架 | Spring Boot 1.5.8, Spring MVC |
| 持久层 | MyBatis 注解 Mapper |
| 数据库 | MySQL |
| 缓存 | Redis, Spring Data Redis |
| 消息队列 | RabbitMQ, Spring AMQP |
| 连接池 | Druid |
| 限流 | Guava RateLimiter |
| 序列化 | Fastjson |
| 前端 | Thymeleaf, jQuery, Bootstrap |
| 构建 | Maven |

## 3. 包结构

```text
com.jesper.seckill
  MainApplication.java          启动类
  config                        Web 配置和用户参数解析
  controller                    Controller 层
  dto                           内部数据传输对象
  entity                        数据库实体
  exception                     全局异常
  mapper                        MyBatis Mapper
  rabbitmq                      MQ 配置、消息体、发送者、消费者
  redis                         Redis key 前缀和 Redis 操作封装
  result                        Result 和 CodeMsg
  service                       核心业务逻辑
  util                          工具类
  validator                     参数校验注解
  vo                            前端展示对象
```

## 4. 核心模块

### 4.1 Controller 层

| 类 | 职责 |
| --- | --- |
| `LoginController` | 登录页和登录接口 |
| `GoodsController` | 商品列表、商品详情页面和详情接口 |
| `SeckillController` | 秒杀请求入口和秒杀结果查询 |
| `OrderController` | 订单详情和订单支付 |
| `UserController` | 当前登录用户信息 |

Controller 层只做参数接收、登录态校验和 service 调用。秒杀入口中的复杂逻辑已经下沉到 `SeckillService`。

### 4.2 Service 层

| 类 | 职责 |
| --- | --- |
| `UserService` | 登录、token 写入 Redis、用户对象缓存 |
| `GoodsService` | 商品 DTO 缓存、库存展示、数据库扣库存 |
| `SeckillService` | 秒杀入口、Redis 预占、MQ 入队、订单超时关闭 |
| `OrderService` | 创建订单、支付订单、关闭未支付订单 |

### 4.3 Redis 层

`RedisService` 统一封装 Redis 的 `get`、`set`、`delete`、`exists`、`incr`、`decr` 操作。对象和字符串转换由 `BeanUtil` 负责，避免序列化逻辑耦合在 Redis 操作类中。

关键 key：

| Key 类 | 前缀 | 说明 |
| --- | --- | --- |
| `GoodsKey.getGoodsStock` | `gs` | 秒杀当前可售库存 |
| `GoodsKey.getGoodsList` | `gdl` | 商品列表 DTO 缓存 |
| `GoodsKey.getGoodsDetail` | `gdd` | 商品详情 DTO 缓存 |
| `SeckillKey.isGoodsOver` | `go` | 商品售罄标记 |
| `OrderKey.getSeckillOrderByRequestId` | `seckill_request` | requestId 到秒杀订单的缓存 |
| `UserKey.token` | `tk` | 登录 token |

### 4.4 RabbitMQ 层

| 类 | 职责 |
| --- | --- |
| `MQConfig` | 声明秒杀队列、Topic 演示队列、订单超时延迟队列 |
| `MQSender` | 发送秒杀消息和订单超时消息 |
| `MQReceiver` | 消费秒杀下单消息和订单超时消息 |
| `SeckillMessage` | 秒杀消息体 |
| `OrderTimeoutMessage` | 未支付订单超时检查消息体 |

队列：

| 队列 | 说明 |
| --- | --- |
| `queue` | 秒杀下单队列 |
| `order.timeout.delay.queue` | 订单超时延迟队列，TTL 2 分钟 |
| `order.timeout.queue` | TTL 到期后真正消费的订单关闭队列 |
| `topic.queue1` / `topic.queue2` | Topic 交换机演示队列 |

订单超时采用 RabbitMQ TTL + 死信交换机实现：

```text
创建订单
 -> 发送 OrderTimeoutMessage 到 order.timeout.delay.queue
 -> 消息等待 120000ms
 -> TTL 到期后进入死信交换机 order.timeout.exchange
 -> 路由到 order.timeout.queue
 -> 消费者检查订单状态
```

## 5. 数据库模型

### 5.1 `sk_user`

用户表。登录账号使用手机号作为用户 id，密码为二次 MD5 后的结果。

### 5.2 `sk_goods`

普通商品表，保存商品名称、标题、图片、详情、原价和普通库存。

### 5.3 `sk_goods_seckill`

秒杀商品表，保存秒杀价、秒杀库存、秒杀开始/结束时间和乐观锁版本号。

库存扣减 SQL：

```sql
update sk_goods_seckill
set stock_count = stock_count - 1,
    version = version + 1
where goods_id = ?
  and stock_count > 0
  and version = ?
```

`stock_count > 0` 防止库存扣成负数，`version` 用于乐观锁冲突检测。

### 5.4 `sk_order_info`

订单主表。

订单状态：

```text
0 未支付
1 已支付
6 已关闭
```

### 5.5 `sk_order`

秒杀订单表。当前版本使用 `request_id` 唯一索引做幂等：

```sql
UNIQUE KEY u_request_id (request_id)
```

这样同一个用户可以多次购买同一个秒杀商品，但同一次请求不会因为 MQ 重复消费而创建多笔订单。

## 6. 登录流程

```text
用户提交手机号和密码
 -> LoginController.doLogin
 -> UserService.login
 -> UserService.getById 优先查 Redis，未命中查 DB
 -> 校验密码
 -> UUID 生成 token
 -> Redis: token -> user
 -> Cookie 写入 token
```

后续请求通过 `UserArgumentResolver` 从 cookie 或参数中获取 token，再从 Redis 解析当前用户。

## 7. 商品查询流程

商品列表：

```text
GET /goods/to_list
 -> GoodsService.listGoodsDtoWithCurrentStock
 -> 商品 DTO 优先读 Redis
 -> 未命中查 DB 并写缓存
 -> 库存字段用 Redis 的 gs{goodsId} 覆盖
 -> 渲染 Thymeleaf 列表
```

商品详情：

```text
GET /goods/detail/{goodsId}
 -> GoodsService.getGoodsDtoByGoodsIdWithCurrentStock
 -> 商品详情 DTO 优先读 Redis
 -> 未命中查 DB 并写缓存
 -> 库存字段用 Redis 的当前预占库存覆盖
 -> 返回 JSON
```

这样前端看到的是当前可售库存，而不是可能已经过期的商品 DTO 缓存库存。

## 8. 秒杀主链路

### 8.1 启动预热

`SeckillService` 实现 `InitializingBean`：

```text
应用启动
 -> goodsService.listGoodsDto()
 -> 遍历所有秒杀商品
 -> Redis 写入 GoodsKey.getGoodsStock
 -> 初始化本地售罄标记和 Redis 售罄标记
```

因此秒杀库存会在启动时加载到 Redis。商品详情 DTO 仍然是按访问懒加载。

### 8.2 秒杀入口

```text
POST /seckill/do_seckill
 -> SeckillController.list
 -> seckillService.enqueueSeckill
 -> RateLimiter 限流
 -> localOverMap 判断本机是否已知售罄
 -> Redis decr 预减库存
 -> 生成 requestId
 -> 发送 SeckillMessage 到 RabbitMQ
 -> 返回 requestId
```

`RedisService.decr` 使用 Redis 单命令原子自减，不需要在 Java 层对库存自减再加锁。

### 8.3 异步创建订单

```text
RabbitMQ queue 有消息
 -> MQReceiver.receive
 -> 反序列化 SeckillMessage
 -> seckillService.seckill(user, goodsId, requestId)
 -> 创建 sk_order_info 未支付订单
 -> 创建 sk_order 秒杀订单
 -> 写 requestId 缓存
 -> 发送订单超时延迟消息
```

如果 MQ 重复投递同一条消息，`sk_order.request_id` 唯一索引会阻止重复创建。消费者捕获 `DuplicateKeyException` 后正常返回，避免消息反复重新入队。

## 9. 支付链路

秒杀成功后订单仍是未支付状态，支付接口才真正扣数据库库存：

```text
POST /order/pay
 -> OrderController.pay
 -> OrderService.payOrder
 -> 校验订单存在且属于当前用户
 -> 如果订单已支付，直接返回订单
 -> 如果订单不是未支付，返回失败
 -> 条件更新 status=0 -> status=1
 -> 扣减数据库秒杀库存
 -> 清理商品详情和列表缓存
 -> 返回支付成功
```

事务关键点：

- `payOrder` 上有 `@Transactional`。
- 订单状态更新和数据库库存扣减处于同一个事务中。
- 如果库存扣减失败，会抛出 `RuntimeException`，Spring 默认回滚事务。
- 因此不会提交“订单已支付但数据库库存未扣”的状态。

支付和订单超时关闭都使用 `status = 0` 条件更新，二者并发时只有一个能成功。

## 10. 未支付订单超时释放

创建未支付订单后发送 `OrderTimeoutMessage`：

```text
OrderTimeoutMessage
  orderId
  goodsId
```

2 分钟后消费：

```text
MQReceiver.receiveOrderTimeout
 -> SeckillService.closeTimeoutOrder
 -> 查询订单
 -> 如果订单 status=1，说明已支付，忽略
 -> 如果订单 status=0，尝试关闭订单
 -> update sk_order_info set status = 6 where id = ? and status = 0
 -> 更新成功后 Redis 库存 incr
 -> 清除 localOverMap 和 Redis 售罄标记
```

这里释放的是 Redis 预占库存。数据库库存只有支付成功时才扣，所以超时未支付时不需要回补数据库库存。

## 11. 前端页面

| 页面 | 说明 |
| --- | --- |
| `/login/to_login` | 登录页 |
| `/goods/to_list` | 商品列表 |
| `/goods_detail.htm?goodsId=1` | 静态商品详情页，通过 AJAX 取详情 |
| `/order_detail.htm?orderId=1` | 静态订单详情页，通过 AJAX 取订单详情 |
| `/pay_success.htm?orderId=1` | 支付成功页 |

商品详情页秒杀成功后不会立刻拿到订单，而是根据 `requestId` 轮询：

```text
/seckill/result?requestId=xxx&goodsId=1
```

支付成功后跳转到支付成功页，再返回订单详情时会刷新页面，避免浏览器历史缓存展示旧状态。

## 12. 一致性设计

当前项目的一致性边界如下：

1. Redis 预减库存用于入口削峰和库存预占。
2. RabbitMQ 负责异步创建订单，降低 HTTP 请求线程压力。
3. `request_id` 唯一索引用于防止同一请求重复消费。
4. 支付时数据库库存扣减使用乐观锁和 `stock_count > 0`。
5. 未支付订单超时后释放 Redis 预占库存。

当前简化点：

- 没有实现真实支付网关和用户余额检查，支付默认成功。
- 没有实现服务重启后的 Redis 库存重建补偿任务。
- 没有实现订单关闭失败后的任务表重试机制。
- 没有实现死信消息的人工排查和告警。
- 没有做多实例下本地售罄标记同步，售罄状态最终仍以 Redis/DB 为准。

## 13. 运行配置

配置文件：

```text
src/main/resources/application.properties
```

默认数据库：

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/seckill
spring.datasource.username=seckill
spring.datasource.password=123456
```

默认 Redis：

```properties
spring.redis.host=127.0.0.1
spring.redis.port=6379
```

默认 RabbitMQ：

```properties
spring.rabbitmq.host=172.17.126.98
spring.rabbitmq.port=5672
spring.rabbitmq.username=seckill
spring.rabbitmq.password=123456
```

如果 RabbitMQ 在本机运行，建议改为：

```properties
spring.rabbitmq.host=127.0.0.1
```

## 14. 初始化和启动

创建数据库：

```sql
CREATE DATABASE seckill DEFAULT CHARACTER SET utf8;
```

导入全量脚本：

```bash
mysql -useckill -p123456 seckill < sql/seckill.sql
```

旧库迁移：

```bash
mysql -useckill -p123456 seckill < sql/migrate_request_id_unique.sql
```

编译：

```bash
mvn -DskipTests compile
```

启动：

```bash
mvn spring-boot:run
```

访问：

```text
http://localhost:8080/login/to_login
```

默认登录账号：

```text
18181818181 / 123456
```

## 15. 后续可优化方向

1. 使用 Lua 脚本把 Redis 查重、库存判断、预减库存和排队标记合成一个原子操作。
2. 为超时订单增加数据库补偿任务，以数据库状态为基准重建 Redis 预占库存。
3. 增加死信队列、重试次数、异常告警和人工补偿入口。
4. 将 MQ 消息体中的完整 `User` 对象改为只传 `userId`，降低消息大小和反序列化耦合。
5. 为订单关闭增加 `reserve_released` 字段，进一步防止重复释放库存。
6. 补充单元测试和集成测试，覆盖支付、超时关闭、重复消息消费等关键路径。
