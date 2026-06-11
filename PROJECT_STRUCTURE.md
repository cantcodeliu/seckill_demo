# Spring Boot 秒杀项目代码结构与启动文档

本文档基于当前目录 `E:\spring_seckill\springboot-seckill` 的实际代码整理，说明项目结构、各模块职责、核心业务流程，以及本地启动前需要准备的 MySQL、Redis、RabbitMQ、JDK、Maven 等环境。

## 1. 项目概览

这是一个 Spring Boot 秒杀学习项目，主要实现：

- 用户登录、登录态保存和共享 Session。
- 商品列表、商品详情、订单详情页面。
- 商品列表/详情的页面缓存和部分静态化。
- Redis 预减库存。
- RabbitMQ 异步排队下单。
- MySQL 乐观锁扣库存，防止超卖。
- 用户参数校验、全局异常处理、基础限流。

当前项目是传统单体 Spring Boot 应用。应用启动后运行在本机 `8080` 端口，中间件默认都连接本机：

| 组件 | 当前配置 | 作用 |
| --- | --- | --- |
| MySQL | `127.0.0.1:3306`，数据库 `seckill`，用户 `root`，密码 `12345678` | 存用户、商品、秒杀库存、订单 |
| Redis | `127.0.0.1:6379`，无密码 | 缓存页面、用户 token、库存、秒杀结果 |
| RabbitMQ | `127.0.0.1:5672`，用户 `guest/guest`，vhost `/` | 秒杀请求异步排队 |
| Web | `localhost:8080` | 浏览器访问项目 |

关键配置文件是 `src/main/resources/application.properties`。

## 2. 技术栈和依赖

项目依赖在 `pom.xml` 中声明：

- Spring Boot `1.5.8.RELEASE`
- Spring MVC：`spring-boot-starter-web`
- Thymeleaf：`spring-boot-starter-thymeleaf`
- MyBatis：`mybatis-spring-boot-starter 1.3.1`
- MySQL JDBC Driver：由 Spring Boot 父 POM 管理版本
- Druid：数据库连接池
- Jedis：Redis 客户端
- Spring AMQP：RabbitMQ 客户端
- FastJSON：对象和字符串序列化
- Commons Codec / Lang3：MD5、字符串工具等
- Guava：`RateLimiter` 限流
- Hibernate Validator / JSR303：参数校验

注意：这是老版本 Spring Boot 项目，建议使用 JDK 8 运行。当前机器上检测到的是 Java 17，可能和 Spring Boot 1.5.x、老版 MySQL 驱动、老版依赖存在兼容问题。

## 3. 目录结构

```text
springboot-seckill
├── pom.xml
├── README.md
├── PROJECT_STRUCTURE.md
├── sql
│   └── seckill.sql
└── src
    └── main
        ├── java
        │   └── com/jesper/seckill
        │       ├── MainApplication.java
        │       ├── dto
        │       ├── entity
        │       ├── config
        │       ├── controller
        │       ├── exception
        │       ├── limit
        │       ├── mapper
        │       ├── rabbitmq
        │       ├── redis
        │       ├── result
        │       ├── service
        │       ├── util
        │       ├── validator
        │       └── vo
        └── resources
            ├── application.properties
            ├── templates
            └── static
```

## 4. Java 包结构说明

### 4.1 启动类

`com.jesper.seckill.MainApplication`

- Spring Boot 入口类。
- 通过 `SpringApplication.run(MainApplication.class, args)` 启动应用。
- 直接在 IDEA 中运行这个类即可启动项目。

### 4.2 `entity`：数据库实体对象

这些类基本对应 MySQL 表结构。

| 类 | 对应表 | 作用 |
| --- | --- | --- |
| `User` | `sk_user` | 用户信息、密码、盐值、登录统计 |
| `Goods` | `sk_goods` | 普通商品信息 |
| `SeckillGoods` | `sk_goods_seckill` | 秒杀商品、库存、时间、版本号 |
| `OrderInfo` | `sk_order_info` | 订单详情 |
| `SeckillOrder` | `sk_order` | 秒杀订单关系表，用于用户和商品唯一约束 |

其中 `sk_order` 表上有唯一索引 `u_uid_gid(user_id, goods_id)`，用来防止同一个用户重复秒杀同一个商品。

### 4.3 `dto`：层间传输对象

| 类 | 作用 |
| --- | --- |
| `LoginDto` | 登录表单参数，包含手机号和密码，并使用 `@IsMobile`、`@NotNull` 校验 |
| `GoodsDto` | `sk_goods` 和 `sk_goods_seckill` 的跨表查询结果，用于 Mapper/Service 层传输 |

### 4.4 `vo`：页面/API 返回对象

| 类 | 作用 |
| --- | --- |
| `GoodsVo` | 商品前端展示对象，包含商品基础信息和秒杀信息 |
| `GoodsDetailVo` | 商品详情接口返回对象，包含商品、用户、倒计时和秒杀状态 |
| `OrderDetailVo` | 订单详情接口返回对象，包含订单和商品 |
| `OrderVo` | 订单前端展示对象 |
| `UserVo` | 用户前端展示对象，不返回密码和盐值 |

### 4.5 `mapper`：MyBatis 数据访问层

项目没有使用 XML Mapper，SQL 都写在注解里。

| Mapper | 主要职责 |
| --- | --- |
| `UserMapper` | 根据用户 ID 查用户、更新密码 |
| `GoodsMapper` | 查询商品列表/详情、查询版本号、按版本号扣库存 |
| `OrderMapper` | 查询秒杀订单、插入订单详情、插入秒杀订单、查询订单详情 |

重点 SQL：

- `GoodsMapper.reduceStockByVersion`：
  - `stock_count > 0` 保证库存大于 0 才扣减。
  - `version = #{version}` 使用乐观锁。
  - 扣库存时同时 `version = version + 1`。
- `OrderMapper.insertSeckillOrder`：
  - 插入 `sk_order`。
  - 表上的唯一索引防止重复秒杀。

### 4.6 `service`：业务层

| Service | 作用 |
| --- | --- |
| `UserService` | 登录、生成 token、写 Cookie、Redis 模拟 Session、用户对象缓存、更新密码 |
| `GoodsService` | 查询商品列表/详情，带乐观锁重试扣库存 |
| `OrderService` | 查询秒杀订单、创建订单和秒杀订单、写订单缓存 |
| `SeckillService` | 秒杀事务：扣库存、创建订单、标记秒杀结束、查询秒杀结果 |

关键点：

- `UserService.login` 校验手机号和密码后生成 UUID token。
- `UserService.addCookie` 把 token 写入 Cookie，同时把 `token -> User` 写入 Redis。
- `OrderService.createOrder` 使用 `@Transactional`，保证插入 `sk_order_info` 和 `sk_order` 在同一事务内完成。
- `SeckillService.seckill` 使用 `@Transactional`，保证扣库存和下订单逻辑一致。
- `GoodsService.reduceStock` 最多重试 5 次乐观锁扣库存。

### 4.7 `controller`：Web 控制层

| Controller | 路径 | 作用 |
| --- | --- | --- |
| `LoginController` | `/login` | 登录页和登录接口 |
| `GoodsController` | `/goods` | 商品列表、商品详情页面缓存、商品详情 JSON 接口 |
| `SeckillController` | `/seckill` | 秒杀提交、秒杀结果轮询、启动时预热库存到 Redis |
| `OrderController` | `/order` | 订单详情 JSON 接口 |
| `UserController` | `/user` | 当前用户信息接口 |
| `DemoController` | `/demo` | 大部分测试接口已注释，当前基本不用 |

主要接口：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/login/to_login` | 登录页面 |
| POST | `/login/do_login` | 登录接口，成功后写 Redis 和 Cookie |
| GET | `/goods/to_list` | 商品列表页面，使用 Redis 页面缓存 |
| GET | `/goods/to_detail2/{goodsId}` | Thymeleaf 商品详情页面，使用 Redis 页面缓存 |
| GET | `/goods/detail/{goodsId}` | 商品详情 JSON，供静态页 `goods_detail.htm` 调用 |
| POST | `/seckill/do_seckill` | 提交秒杀，Redis 预减库存后投递 RabbitMQ |
| GET | `/seckill/result?goodsId=...` | 查询异步秒杀结果 |
| GET | `/order/detail?orderId=...` | 订单详情 JSON |
| GET | `/user/info` | 当前登录用户信息 |

### 4.8 `redis`：Redis 封装和 Key 管理

| 类 | 作用 |
| --- | --- |
| `RedisConfig` | 从 `application.properties` 读取 `redis.*` 配置 |
| `RedisPoolFactory` | 创建 `JedisPool` |
| `RedisService` | 封装 `get/set/delete/exists/incr/decr`，并负责 JSON 序列化 |
| `KeyPrefix` | Redis Key 前缀接口 |
| `BasePrefix` | 统一拼接前缀：类名 + `:` + 业务前缀 |
| `UserKey` | 用户 token 和用户对象缓存 |
| `GoodsKey` | 商品列表、详情、库存缓存 |
| `OrderKey` | 用户商品对应的秒杀订单缓存 |
| `SeckillKey` | 商品是否秒杀结束标记 |

实际 Redis Key 形态示例：

- `UserKey:token{token}`：登录态，2 天过期。
- `UserKey:id{userId}`：用户对象缓存，默认不过期。
- `GoodsKey:gl`：商品列表页面缓存，60 秒过期。
- `GoodsKey:gd{goodsId}`：商品详情页面缓存，60 秒过期。
- `GoodsKey:gs{goodsId}`：秒杀库存，启动时从 MySQL 预热。
- `OrderKey:seckill{userId}_{goodsId}`：秒杀订单缓存。
- `SeckillKey:go{goodsId}`：商品售罄标记。

### 4.9 `rabbitmq`：异步下单

| 类 | 作用 |
| --- | --- |
| `MQConfig` | 声明 RabbitMQ 队列、Topic Exchange 和绑定 |
| `MQSender` | 把秒杀消息序列化为字符串并发送到队列 |
| `MQReceiver` | 监听队列，消费秒杀消息并执行下单 |
| `SeckillMessage` | RabbitMQ 消息体，包含 `User` 和 `goodsId` |

当前代码实际秒杀队列是 `MQConfig.QUEUE`，值为 `queue`。

`MQConfig.SECKILL_QUEUE = "seckill.queue"` 目前只是定义了常量，没有创建 Bean，也没有被发送或监听。

RabbitMQ 会在应用启动并成功连接 broker 后，由 Spring AMQP 自动声明队列和绑定，所以一般不需要手动创建队列。

### 4.10 `config`：Web 参数解析

| 类 | 作用 |
| --- | --- |
| `WebConfig` | 注册自定义 Controller 参数解析器 |
| `UserArgumentResolver` | 当 Controller 方法参数是 `User` 时，从请求参数或 Cookie 中读取 token，再从 Redis 取出用户 |

这就是为什么 Controller 方法里可以直接写：

```java
public Result<User> info(Model model, User user)
```

而不用每个接口都手动解析 Cookie。

### 4.11 `validator`：自定义参数校验

| 类 | 作用 |
| --- | --- |
| `IsMobile` | 自定义手机号校验注解 |
| `IsMobileValidator` | 校验手机号格式，调用 `ValidatorUtil.isMobile` |

手机号规则是 `1\d{10}`。

### 4.12 `exception` 和 `result`：统一返回与异常处理

| 包 | 作用 |
| --- | --- |
| `result.CodeMsg` | 统一错误码和错误信息 |
| `result.Result<T>` | 统一 JSON 响应结构：`code/msg/data` |
| `exception.GlobalException` | 业务异常 |
| `exception.GlobalExceptionHandler` | `@ControllerAdvice` 全局异常处理 |

登录参数校验失败时会进入 `BindException` 分支，返回 `CodeMsg.BIND_ERROR`。

### 4.13 `util`：工具类

| 类 | 作用 |
| --- | --- |
| `MD5Util` | 两次 MD5 加密 |
| `UUIDUtil` | 生成无横线 UUID token |
| `ValidatorUtil` | 手机号正则校验 |
| `DBUtil` | 读取配置并创建 JDBC 连接，主要给压测造数工具使用 |
| `UserUtil` | 批量造用户、调用登录接口生成 token 文件，主要用于 JMeter 压测 |

`UserUtil` 里生成的 token 文件路径写死为 `D:/tokens.txt`，如果要用压测工具，需要按自己的机器修改。

### 4.14 `limit`：限流示例

`RateLimiterDemo` 是 Guava `RateLimiter` 的独立 main 方法演示。

真正用于秒杀接口的限流逻辑在 `SeckillController` 中：

```java
RateLimiter rateLimiter = RateLimiter.create(10);
```

表示每秒大约发放 10 个令牌。接口如果在 1000ms 内拿不到令牌，会返回 `ACCESS_LIMIT_REACHED`。

## 5. resources 目录说明

### 5.1 `application.properties`

项目所有运行配置都在这里：

- Thymeleaf 模板路径、编码和缓存。
- MyBatis 下划线转驼峰配置。
- MySQL/Druid 连接池配置。
- Redis 连接池配置。
- 静态资源缓存配置。
- RabbitMQ 连接、消费并发、重试配置。

需要重点核对：

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/seckill?useUnicode=true&characterEncoding=utf-8&allowMultiQueries=true&useSSL=false
spring.datasource.username=root
spring.datasource.password=12345678

redis.host=127.0.0.1
redis.port=6379

spring.rabbitmq.host=127.0.0.1
spring.rabbitmq.port=5672
spring.rabbitmq.username=guest
spring.rabbitmq.password=guest
spring.rabbitmq.virtual-host=/
```

如果中间件不在本机，就必须把这里的 `host/port/username/password` 改成实际地址。

### 5.2 `templates`

Thymeleaf 动态模板：

| 文件 | 作用 |
| --- | --- |
| `login.html` | 登录页 |
| `goods_list.html` | 商品列表动态模板 |
| `goods_detail.html` | 商品详情动态模板 |
| `order_detail.html` | 订单详情模板，目前主要使用静态页版本 |
| `hello.html` | Demo 模板 |
| `seckill_fail.html` | 秒杀失败页 |

### 5.3 `static`

静态资源：

- `goods_detail.htm`：静态化商品详情页，通过 AJAX 请求 `/goods/detail/{goodsId}`。
- `order_detail.htm`：静态化订单详情页，通过 AJAX 请求 `/order/detail`。
- `js/common.js`：Loading、固定盐、URL 参数解析、日期格式化。
- `js/md5.min.js`：前端第一次 MD5。
- `bootstrap/`、`jquery-validation/`、`layer/`：前端依赖。
- `img/`：商品图片和 README 压测截图。

商品列表页中的详情链接跳转到静态页：

```html
/goods_detail.htm?goodsId=商品ID
```

### 5.4 `sql/seckill.sql`

初始化数据库表和测试数据。

表结构：

| 表 | 作用 |
| --- | --- |
| `sk_user` | 登录用户 |
| `sk_goods` | 商品基础信息 |
| `sk_goods_seckill` | 秒杀商品信息、秒杀库存、开始/结束时间、乐观锁版本号 |
| `sk_order_info` | 订单详情 |
| `sk_order` | 秒杀订单关系，带 `user_id + goods_id` 唯一索引 |

测试账号：

- 手机号：`18181818181`，密码：`123456`
- 手机号：`18217272828`，密码：`123456`

注意：SQL 里的秒杀时间是 `2018` 年。当前日期已经远晚于这些时间，商品详情接口会判断为“秒杀已结束”。如果你希望页面显示“秒杀进行中”，导入 SQL 后执行：

```sql
UPDATE sk_goods_seckill
SET start_date = DATE_SUB(NOW(), INTERVAL 1 MINUTE),
    end_date = DATE_ADD(NOW(), INTERVAL 1 DAY),
    stock_count = 8,
    version = 0;
```

如果是反复调试秒杀，还需要清理旧订单和 Redis 缓存：

```sql
DELETE FROM sk_order;
DELETE FROM sk_order_info;
```

Redis 可以在开发环境执行 `FLUSHDB` 清空当前库。

## 6. 核心业务流程

### 6.1 登录流程

1. 浏览器访问 `/login/to_login`。
2. 用户输入手机号和密码。
3. 前端 `login.html` 使用固定盐 `1a2b3c4d` 对明文密码做第一次 MD5。
4. 请求 `/login/do_login`，提交手机号和第一次 MD5 后的密码。
5. `LoginController` 使用 `@Valid LoginDto` 做参数校验。
6. `UserService.login` 根据手机号查询用户。
7. 后端使用数据库里的随机盐再做第二次 MD5，与 `sk_user.password` 比对。
8. 成功后生成 UUID token。
9. Redis 写入 `UserKey:token{token} -> User`。
10. Cookie 写入 `token`。
11. 前端跳转 `/goods/to_list`。

### 6.2 商品列表流程

1. 浏览器访问 `/goods/to_list`。
2. `UserArgumentResolver` 从 Cookie token 中恢复 `User`。
3. `GoodsController.list` 先查 Redis 页面缓存 `GoodsKey:gl`。
4. 命中缓存则直接返回 HTML 字符串。
5. 未命中则查询 MySQL 商品列表。
6. 使用 Thymeleaf 手动渲染 `goods_list.html`。
7. 渲染后的 HTML 写入 Redis，60 秒过期。
8. 返回 HTML。

### 6.3 商品详情静态化流程

1. 商品列表点击详情，进入 `/goods_detail.htm?goodsId=...`。
2. 这是 `static` 下的静态 HTML，浏览器直接加载。
3. 页面 JS 调用 `/goods/detail/{goodsId}`。
4. 后端返回 `GoodsDetailVo`。
5. 前端渲染商品名、图片、价格、秒杀时间、库存等。

项目里也保留了动态详情接口 `/goods/to_detail2/{goodsId}`，它会手动渲染 `goods_detail.html` 并缓存 HTML。

### 6.4 秒杀异步下单流程

1. 应用启动时，`SeckillController.afterPropertiesSet` 查询所有秒杀商品。
2. 每个商品的 `stock_count` 写入 Redis：`GoodsKey:gs{goodsId}`。
3. 用户点击“立即秒杀”，请求 `POST /seckill/do_seckill`。
4. 先经过 Guava `RateLimiter` 限流。
5. 校验用户是否登录。
6. 查看本地内存标记 `localOverMap`，如果商品已售罄，直接返回秒杀结束。
7. Redis 执行 `decr` 预减库存。
8. 如果 Redis 库存小于 0，标记本地售罄并返回。
9. 查询 Redis 中的秒杀订单缓存，防止重复秒杀。
10. 构造 `SeckillMessage(user, goodsId)`。
11. `MQSender` 发送消息到 RabbitMQ 队列 `queue`。
12. 接口立即返回 `0`，表示排队中。
13. 前端轮询 `/seckill/result?goodsId=...`。
14. `MQReceiver` 消费队列消息。
15. 消费端再次查库存、查是否重复秒杀。
16. `SeckillService.seckill` 执行事务：MySQL 乐观锁扣库存，成功则创建订单。
17. 创建订单后把 `OrderKey:seckill{userId}_{goodsId}` 写入 Redis。
18. 轮询接口发现订单存在后返回 `orderId`。
19. 前端跳转 `/order_detail.htm?orderId=...`。

轮询结果含义：

| 返回值 | 含义 |
| --- | --- |
| `orderId > 0` | 秒杀成功 |
| `0` | 仍在排队 |
| `-1` | 秒杀失败或商品售罄 |

## 7. 当前代码与 README 的差异

README 提到了“数学公式验证码”，但当前 Java 代码里没有看到验证码生成、校验接口，`SeckillController.do_seckill` 也没有验证码参数。因此当前代码实际启动后不包含验证码功能。

README 还描述了 `seckill.queue`，但当前代码实际发送和监听的是 `queue`。

## 8. 本机当前环境检查结果

我在当前机器上做了只读检查，结果如下：

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| Java | 已安装，版本 `17.0.11` | 建议为此项目安装并使用 JDK 8 |
| Maven | 未找到 `mvn` 命令 | 需要安装 Maven 或用 IDEA 自带 Maven |
| Docker | 未找到 `docker` 命令 | 如采用 Docker 启动中间件，需要先安装 Docker Desktop |
| MySQL 端口 | `127.0.0.1:3306` 可连接 | 本机有 MySQL 服务监听 |
| MySQL 账号 | `root/12345678` 登录失败 | 与 `application.properties` 中密码不一致，需要改配置或改 MySQL 密码 |
| Redis 端口 | `127.0.0.1:6379` 不通 | Redis 未启动或未安装 |
| RabbitMQ 端口 | `127.0.0.1:5672` 不通 | RabbitMQ 未启动或未安装 |
| Redis CLI | 未找到 `redis-cli` | 未安装 Redis 客户端或未加入 PATH |
| RabbitMQ CLI | 未找到 `rabbitmqctl` | 未安装 RabbitMQ 或未加入 PATH |

## 9. 推荐启动准备：使用 Docker 启动中间件

这是最推荐的本地方式。项目配置全部指向 `127.0.0.1`，所以容器只要把端口映射到本机即可，不需要改 Java 代码。

### 9.1 安装 Docker Desktop

Windows 上安装 Docker Desktop：

1. 参考 Docker 官方 Windows 安装文档安装 Docker Desktop。
2. Docker Desktop 推荐使用 WSL 2 后端。
3. 安装完成后启动 Docker Desktop。
4. 打开新的 PowerShell，验证：

```powershell
docker --version
docker compose version
```

如果命令不存在，说明 Docker 没装好或 PATH 没刷新。

### 9.2 启动 Redis

```powershell
docker run -d --name seckill-redis -p 6379:6379 redis:latest
```

检查：

```powershell
docker ps
Test-NetConnection -ComputerName 127.0.0.1 -Port 6379
```

项目不要求 Redis 预建任何 key，应用启动时会自动写入秒杀库存等数据。

### 9.3 启动 RabbitMQ

```powershell
docker run -d --name seckill-rabbitmq -p 5672:5672 -p 15672:15672 rabbitmq:4-management
```

检查：

```powershell
docker ps
Test-NetConnection -ComputerName 127.0.0.1 -Port 5672
```

RabbitMQ 管理后台：

- 地址：`http://localhost:15672`
- 用户名：`guest`
- 密码：`guest`

应用连接的是 AMQP 端口 `5672`，`15672` 只是管理后台端口。

### 9.4 启动 MySQL

当前机器已有 MySQL 监听 `3306`，如果你继续使用本机 MySQL，就不要再用 Docker 映射 `3306`。你有两个选择。

选择 A：继续使用本机 MySQL。

1. 把 `application.properties` 里的密码改成你本机 root 密码；或者把 MySQL root 密码改为 `12345678`。
2. 创建数据库并导入脚本。下面的 `你的密码` 替换成你本机 MySQL root 的真实密码，注意 `-p` 和密码之间不要加空格：

```powershell
mysql -uroot -p你的密码 -e "CREATE DATABASE IF NOT EXISTS seckill DEFAULT CHARACTER SET utf8;"
Get-Content -Raw .\sql\seckill.sql | mysql --default-character-set=utf8 -uroot -p你的密码 seckill
```

选择 B：停止本机 MySQL，使用 Docker MySQL。

```powershell
docker run -d --name seckill-mysql `
  -p 3306:3306 `
  -e MYSQL_ROOT_PASSWORD=12345678 `
  -e MYSQL_DATABASE=seckill `
  mysql:8.0 `
  --character-set-server=utf8mb4 `
  --collation-server=utf8mb4_unicode_ci `
  --default-authentication-plugin=mysql_native_password
```

导入 SQL：

```powershell
Get-Content -Raw .\sql\seckill.sql | docker exec -i seckill-mysql mysql --default-character-set=utf8 -uroot -p12345678 seckill
```

检查表：

```powershell
docker exec -it seckill-mysql mysql -uroot -p12345678 -D seckill -e "SHOW TABLES;"
```

说明：项目使用的是老 MySQL 驱动，MySQL 8 默认认证方式可能不兼容，所以 Docker 命令里加了 `--default-authentication-plugin=mysql_native_password`。

## 10. 不使用 Docker 的本机安装方式

### 10.1 安装 JDK 8

建议安装 Eclipse Temurin JDK 8 或其他 JDK 8 发行版。

安装后确认：

```powershell
java -version
echo $env:JAVA_HOME
```

IDEA 中也要把 Project SDK 和运行配置切到 JDK 8。

### 10.2 安装 Maven

安装 Apache Maven 后，把 Maven 的 `bin` 目录加入 PATH。

验证：

```powershell
mvn -version
```

如果使用 IDEA，也可以使用 IDEA 自带 Maven，但命令行启动仍需要 `mvn` 在 PATH 中。

### 10.3 安装 MySQL

Windows 推荐使用 MySQL Installer 安装 MySQL Server。

本项目最少需要：

- MySQL 服务监听 `3306`。
- 存在数据库 `seckill`。
- `application.properties` 中配置的账号密码能登录。
- 已导入 `sql/seckill.sql`。

如果你使用 MySQL 8，建议创建兼容老驱动的账号，例如：

```sql
CREATE USER 'seckill'@'localhost' IDENTIFIED WITH mysql_native_password BY '12345678';
GRANT ALL PRIVILEGES ON seckill.* TO 'seckill'@'localhost';
FLUSH PRIVILEGES;
```

然后把配置改为：

```properties
spring.datasource.username=seckill
spring.datasource.password=12345678
```

### 10.4 安装 Redis

Redis 官方更推荐在 Linux、容器或 WSL 环境运行。Windows 本机开发建议优先用 Docker。

如果不用 Docker，可以在 WSL Ubuntu 里安装：

```bash
sudo apt update
sudo apt install redis-server
sudo service redis-server start
redis-cli ping
```

确认 Windows 能访问：

```powershell
Test-NetConnection -ComputerName 127.0.0.1 -Port 6379
```

如果 Redis 开启密码，需要在 `application.properties` 增加：

```properties
redis.password=你的密码
```

### 10.5 安装 RabbitMQ

Windows 本机安装 RabbitMQ 有两种方式：

方式 A：Chocolatey。

```powershell
choco install rabbitmq
```

方式 B：官方安装器。

1. 先安装 64 位 Erlang/OTP，版本必须满足 RabbitMQ 当前版本要求。
2. 再安装 RabbitMQ Windows Installer。
3. RabbitMQ 会作为 Windows Service 启动。
4. 在 RabbitMQ `sbin` 目录执行：

```powershell
rabbitmqctl.bat status
rabbitmq-plugins.bat enable rabbitmq_management
```

端口：

- `5672`：应用连接 RabbitMQ 的 AMQP 端口。
- `15672`：RabbitMQ 管理后台，启用 management 插件后可访问。

本项目默认使用 `guest/guest`，RabbitMQ 官方默认限制 `guest` 只能本机登录。因为本项目连接 `127.0.0.1`，本地开发可以直接用。

## 11. 启动项目步骤

### 11.1 启动顺序

建议按这个顺序：

1. 启动 MySQL。
2. 创建 `seckill` 数据库并导入 `sql/seckill.sql`。
3. 启动 Redis。
4. 启动 RabbitMQ。
5. 检查三个端口。
6. 启动 Spring Boot 应用。
7. 访问登录页。

端口检查：

```powershell
Test-NetConnection -ComputerName 127.0.0.1 -Port 3306
Test-NetConnection -ComputerName 127.0.0.1 -Port 6379
Test-NetConnection -ComputerName 127.0.0.1 -Port 5672
```

### 11.2 用 IDEA 启动

1. 用 IDEA 打开项目根目录。
2. 等待 Maven 依赖导入完成。
3. 设置 Project SDK 为 JDK 8。
4. 确认 `application.properties` 中 MySQL 密码正确。
5. 运行 `com.jesper.seckill.MainApplication`。
6. 浏览器访问：

```text
http://localhost:8080/login/to_login
```

登录：

```text
手机号：18181818181
密码：123456
```

### 11.3 用 Maven 命令启动

项目没有 Maven Wrapper，所以需要本机安装 Maven。

```powershell
mvn clean package -DskipTests
mvn spring-boot:run
```

也可以打包后运行：

```powershell
java -jar .\target\jesper_seckill.jar
```

## 12. 常见问题

### 12.1 MySQL 登录失败

现象：

```text
Access denied for user 'root'@'localhost'
```

处理：

- 把 `application.properties` 的 `spring.datasource.password` 改为真实密码。
- 或者在 MySQL 中创建一个专用用户，再修改配置。
- 当前机器上 `root/12345678` 已检测为登录失败，所以必须处理这个问题。

### 12.2 Redis 连接失败

现象：

```text
Connection refused: 127.0.0.1:6379
```

处理：

- 启动 Redis。
- 检查 `Test-NetConnection 127.0.0.1 -Port 6379`。
- 如果 Redis 有密码，补充 `redis.password`。

### 12.3 RabbitMQ 连接失败

现象：

```text
Connection refused: 127.0.0.1:5672
```

处理：

- 启动 RabbitMQ。
- 检查 `Test-NetConnection 127.0.0.1 -Port 5672`。
- 打开 `http://localhost:15672` 确认 broker 正常。

### 12.4 商品一直显示秒杀已结束

原因：`sql/seckill.sql` 中 `sk_goods_seckill.start_date/end_date` 是 2018 年数据。

处理：

```sql
UPDATE sk_goods_seckill
SET start_date = DATE_SUB(NOW(), INTERVAL 1 MINUTE),
    end_date = DATE_ADD(NOW(), INTERVAL 1 DAY);
```

### 12.5 重复调试时提示重复秒杀

原因：

- `sk_order` 中已经存在同一个 `user_id + goods_id`。
- Redis 中也可能存在订单缓存。

开发环境重置：

```sql
DELETE FROM sk_order;
DELETE FROM sk_order_info;
UPDATE sk_goods_seckill SET stock_count = 8, version = 0;
```

同时清 Redis：

```powershell
docker exec -it seckill-redis redis-cli FLUSHDB
```

如果不是 Docker Redis，就用本机 `redis-cli FLUSHDB`。

### 12.6 Maven 找不到

现象：

```text
mvn is not recognized
```

处理：

- 安装 Maven。
- 把 Maven `bin` 目录加入 PATH。
- 重新打开 PowerShell。
- 执行 `mvn -version` 验证。

### 12.7 Java 版本不匹配

当前机器 Java 是 17。这个项目基于 Spring Boot 1.5.8，建议使用 JDK 8。

处理：

- 安装 JDK 8。
- 设置 `JAVA_HOME` 指向 JDK 8。
- IDEA Project SDK 选择 JDK 8。
- Maven 命令行也确认 `mvn -version` 显示 Java 8。

## 13. 启动前最终检查清单

- `application.properties` 中 MySQL 账号密码正确。
- MySQL 中存在 `seckill` 数据库。
- `sql/seckill.sql` 已导入。
- `sk_goods_seckill` 秒杀时间已更新到当前时间附近。
- Redis `6379` 端口可连接。
- RabbitMQ `5672` 端口可连接。
- RabbitMQ 管理后台 `15672` 可打开。
- 使用 JDK 8 启动项目。
- Maven 依赖已下载完成。
- 访问 `http://localhost:8080/login/to_login`。

## 14. 参考官方文档

- Docker Desktop Windows 安装：https://docs.docker.com/desktop/setup/install/windows-install/
- Redis Docker 运行：https://redis.io/tutorials/operate/orchestration/docker/
- RabbitMQ 安装：https://www.rabbitmq.com/docs/download
- RabbitMQ Windows 安装：https://www.rabbitmq.com/docs/install-windows
- RabbitMQ Management 插件端口：https://www.rabbitmq.com/docs/management
- MySQL Docker 镜像：https://hub.docker.com/_/mysql/
- MySQL Windows 安装：https://dev.mysql.com/doc/refman/8.0/en/windows-installation.html
- Apache Maven 安装：https://maven.apache.org/install
- Eclipse Temurin JDK 安装：https://adoptium.net/installation/
