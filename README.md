# seckill_demo

`seckill_demo` 是一个基于 Spring Boot 的秒杀下单示例项目，核心目标是演示高并发秒杀场景下的削峰、缓存、异步下单、库存预占、支付扣库存和超时释放预占库存。

当前代码已经从传统“一人一件”的秒杀模型调整为：同一用户可以多次购买同一秒杀商品；系统通过 `request_id` 保证同一次请求不会被重复消费。

## 技术栈

- Java 8 编译目标，当前本地可用 JDK 17 编译
- Spring Boot 1.5.8
- Spring MVC
- MyBatis 注解 Mapper
- MySQL
- Redis
- RabbitMQ
- Druid 连接池
- Guava RateLimiter
- Fastjson
- Thymeleaf、jQuery、Bootstrap

## 核心能力

- 登录和分布式 Session：登录成功后生成 token，用户信息写入 Redis，并通过 cookie 维持登录状态。
- 商品列表和详情：商品 DTO 缓存到 Redis，库存展示优先读取 Redis 中的当前可售库存。
- 秒杀入口削峰：使用 Guava `RateLimiter` 做入口限流。
- 本地售罄标记：商品售罄后写入本地 `localOverMap`，减少无效 Redis 访问。
- Redis 库存预占：秒杀请求先对 Redis 库存执行原子预减，成功后再进入 MQ。
- RabbitMQ 异步下单：HTTP 请求线程只负责入队，真正创建订单由消费者异步执行。
- `request_id` 幂等：每次秒杀请求生成唯一 `requestId`，数据库通过 `sk_order.request_id` 唯一索引防止同一请求重复消费。
- 支付扣库存：秒杀成功先创建未支付订单，点击支付后才扣减数据库秒杀库存。
- 订单超时关闭：创建订单后发送 2 分钟延迟消息，订单仍未支付则关闭订单并回补 Redis 预占库存。
- 前端轮询：秒杀请求返回 `requestId`，前端轮询 `/seckill/result` 获取订单创建结果。

## 业务流程

### 1. 登录

```text
POST /login/do_login
 -> UserService.login
 -> 校验手机号和密码
 -> 生成 token
 -> Redis 写入 token -> user
 -> Cookie 写入 token
```

测试账号见 `sql/seckill.sql`，默认账号：

```text
18181818181 / 123456
```

### 2. 秒杀下单

```text
POST /seckill/do_seckill
 -> SeckillController
 -> SeckillService.enqueueSeckill
 -> RateLimiter 限流
 -> 本地售罄标记检查
 -> Redis 库存 decr 预占
 -> 生成 requestId
 -> RabbitMQ 发送 SeckillMessage
 -> 返回 requestId
```

MQ 消费端：

```text
MQReceiver.receive
 -> SeckillService.seckill
 -> 根据 goodsId 查询商品
 -> 创建 sk_order_info 未支付订单 status=0
 -> 创建 sk_order 秒杀订单记录，写入 request_id
 -> 缓存 requestId -> SeckillOrder
 -> 发送 2 分钟订单超时延迟消息
```

### 3. 秒杀结果轮询

```text
GET /seckill/result?requestId=xxx&goodsId=1
 -> 返回 orderId：订单创建成功
 -> 返回 0：仍在排队
 -> 返回 -1：商品已售罄
```

### 4. 支付

```text
POST /order/pay
 -> OrderService.payOrder
 -> 条件更新订单 status=0 -> status=1
 -> 扣减数据库 sk_goods_seckill.stock_count
 -> 清理商品详情和商品列表缓存
 -> 返回支付成功
```

支付逻辑做了事务保护：如果数据库库存扣减失败，会抛出运行时异常，Spring 事务会回滚订单状态更新。

### 5. 未支付订单超时释放

```text
创建订单成功
 -> MQSender.sendOrderTimeoutMessage
 -> 消息进入 order.timeout.delay.queue
 -> 2 分钟 TTL 到期
 -> 死信转发到 order.timeout.queue
 -> MQReceiver.receiveOrderTimeout
 -> SeckillService.closeTimeoutOrder
 -> 若订单仍为 status=0，则更新为 status=6
 -> Redis 秒杀库存 incr 回补
 -> 清除本地售罄标记和 Redis 售罄标记
```

当前实现是教学和简化版本：如果服务在超时消息处理期间宕机，可能出现 Redis 预占库存未回补的情况。可以在后续版本中增加启动补偿任务，以数据库订单状态为基准修复 Redis 库存。

## 重要接口

| 接口 | 方法 | 说明 |
| --- | --- | --- |
| `/login/to_login` | GET | 登录页 |
| `/login/do_login` | POST | 登录 |
| `/goods/to_list` | GET | 商品列表页 |
| `/goods/detail/{goodsId}` | GET | 商品详情数据 |
| `/seckill/do_seckill` | POST | 提交秒杀请求 |
| `/seckill/result` | GET | 查询秒杀结果 |
| `/order/detail` | GET | 查询订单详情 |
| `/order/pay` | POST | 支付订单 |

## RabbitMQ 队列

| 名称 | 作用 |
| --- | --- |
| `queue` | 秒杀下单队列 |
| `order.timeout.delay.queue` | 订单超时延迟队列，TTL 为 120000ms |
| `order.timeout.queue` | 延迟到期后的订单关闭消费队列 |
| `topic.queue1` / `topic.queue2` | Topic 模式演示队列 |

## Redis 关键 Key

| Key 前缀 | 说明 |
| --- | --- |
| `gs` | 秒杀库存，`GoodsKey.getGoodsStock` |
| `gdl` | 商品列表 DTO 缓存 |
| `gdd` | 商品详情 DTO 缓存 |
| `go` | 商品售罄标记 |
| `seckill_request` | `requestId -> SeckillOrder` |
| `tk` | 登录 token |

## 数据库说明

主要表：

- `sk_user`：用户信息。
- `sk_goods`：普通商品信息。
- `sk_goods_seckill`：秒杀商品信息、秒杀价、库存和乐观锁版本号。
- `sk_order_info`：订单主表。
- `sk_order`：秒杀订单表，使用 `request_id` 唯一索引做消息幂等。

订单状态：

```text
0 未支付
1 已支付
6 已关闭
```

如果是全新数据库，执行：

```sql
sql/seckill.sql
```

如果是旧库升级到 `request_id` 幂等模型，执行：

```sql
sql/migrate_request_id_unique.sql
```

不要在已有数据的库上随意重复执行 `seckill.sql`，它包含删表重建逻辑。

## 本地运行

### 1. 准备依赖

需要本地启动：

- MySQL
- Redis
- RabbitMQ

RabbitMQ 需要存在项目配置中的账号：

```bash
rabbitmqctl add_user seckill 123456
rabbitmqctl set_user_tags seckill administrator
rabbitmqctl set_permissions -p / seckill ".*" ".*" ".*"
```

如果 RabbitMQ 跑在本机，建议把 `src/main/resources/application.properties` 中的：

```properties
spring.rabbitmq.host=172.17.126.98
```

改为：

```properties
spring.rabbitmq.host=127.0.0.1
```

### 2. 初始化数据库

创建数据库：

```sql
CREATE DATABASE seckill DEFAULT CHARACTER SET utf8;
```

导入脚本：

```bash
mysql -useckill -p123456 seckill < sql/seckill.sql
```

### 3. 编译

```bash
mvn -DskipTests compile
```

### 4. 启动

```bash
mvn spring-boot:run
```

浏览器访问：

```text
http://localhost:8080/login/to_login
```

## 目录结构

```text
src/main/java/com/jesper/seckill
  config       Web MVC 配置和用户参数解析
  controller   Web 接口层
  dto          后端内部传输对象
  entity       数据库实体
  exception    全局异常处理
  mapper       MyBatis Mapper
  rabbitmq     MQ 配置、发送、消费和消息体
  redis        Redis Key 前缀和 RedisService
  result       统一返回结果和错误码
  service      核心业务逻辑
  util         工具类
  validator    自定义参数校验
  vo           前端展示对象
```

更详细的设计说明见 [PROJECT_DOCUMENTATION.md](PROJECT_DOCUMENTATION.md)。

## 编译验证

当前代码已通过：

```bash
mvn -q -DskipTests compile
```
