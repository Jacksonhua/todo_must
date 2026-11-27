# AGENTS.md —— 代码红线

> 本文件是**行级红线**。违反即拒绝合并，不需要解释。
> 每条红线后面标了**怎么检查**，能自动查的就不靠人眼。
>
> 配套文档：技术约束见 `docs/tech-stack.md`，开发流程见 `docs/workflow.md`，
> 领域术语见 `GLOSSARY.md`，设计规格见 `docs/SPEC.md`。

## 0. 适用范围

`backend/`（Java / Spring Boot）与 `miniprogram/`（原生微信小程序）同时适用。
标注 **[后端]** / **[前端]** 的条目只针对对应一侧。

---

## 1. 依赖注入

- **[后端]** 一律使用**构造器注入**。禁止 `@Autowired` 字段注入、禁止 setter 注入。
  单构造器不需要写 `@Autowired` 注解。
- **[后端]** 依赖字段声明为 `private final`。
- **[后端]** 禁止在 Bean 里 `new` 另一个 Bean；跨 Bean 协作必须走注入。
- 检查：IDE  inspection `SpringAnnotationsInjection`；禁用 `@Autowired` 在字段上的写法。

## 2. 统一响应体

- **[后端]** 所有 HTTP 接口返回统一结构，**不得有裸对象返回**：

  ```json
  { "code": 0, "message": "ok", "data": { } }
  ```

- **[后端]** `data` 可为 `null`，但 `code` 和 `message` **永远存在**。
- **[后端]** `message` 面向**开发者**，不面向终端用户；面向用户的文案由前端维护。
- **[后端]** `code = 0` 表示成功。**非 0 时 HTTP status = `code / 100`（整除）**，
  即 `40901 → HTTP 409`、`50301 → HTTP 503`。禁止一律返回 HTTP 200 再靠 `code` 表达错误。
- **[后端]** 统一由 `R<T>` 封装，禁止在 Controller 里手工拼 Map。
- **[前端]** 统一走 `utils/request.js`；禁止在页面里直接 `wx.request`。
- 检查：`GlobalExceptionHandler` 是唯一的异常出口；Controller 返回类型必须是 `R<...>`。

## 3. 异常体系

- **[后端]** 业务异常统一用 `BusinessException`，携带**业务错误码**。
- **[后端]** 错误码分段（与 HTTP status 对齐）：

  | 段 | 含义 | HTTP |
  |---|---|---|
  | `400xx` | 参数/请求格式错误 | 400 |
  | `401xx` | 未认证 | 401 |
  | `403xx` | 无权限 | 403 |
  | `404xx` | 资源不存在 | 404 |
  | `409xx` | 状态冲突（重复操作、并发） | 409 |
  | `422xx` | 业务规则不允许 | 422 |
  | `500xx` | 内部错误 | 500 |
  | `503xx` | 外部依赖失败（微信/DB） | 503 |

- **[后端]** 错误码**集中定义**在 `ErrorCode` 枚举里，**禁止散落的魔法数字**。
- **[后端]** 禁止吞异常：`catch` 之后必须处理、转换或重新抛出。
  禁止空的 `catch {}`、禁止 `catch (Exception e) { log.error(...); }` 却不返回任何语义。
- **[后端]** `BusinessException` 不打 error 级别日志（它是预期内的业务分支），
  用 warn 或不记；未预期异常由 `GlobalExceptionHandler` 统一记 error。
- 检查：`catch` 块必须有非空处理；`ErrorCode` 里没有裸数字。

## 4. 安全

- **[后端]** 口令一律用 `BCryptPasswordEncoder`。**禁止** MD5 / SHA1 / 明文 / 可逆加密。
  > 当前项目没有口令（微信 openid 登录），这条是扩展时的红线。
- **[后端]** **凭据不入库**：`AppSecret`、`JWT 密钥`、数据库/Redis 密码一律走环境变量或配置中心，
  **禁止**写进代码、写进 `application.yml` 提交版本、存进数据库。
- **[后端]** `session_key` **只存 Redis（带 TTL），禁止落 MySQL**。
- **[后端]** **禁止**在日志里打印完整的 `openid`、JWT、`session_key`、`AppSecret`、手机号。
  需要关联时打印哈希或后 4 位。
- **[后端]** 使用 **Spring Security 标准机制**：通过 `SecurityFilterChain` Bean 配置，
  认证过滤器实现 `OncePerRequestFilter`，认证结果放进 `SecurityContextHolder`。
  **禁止**自建 `HandlerInterceptor` 做认证、**禁止**用 `ThreadLocal` 存当前用户。
- **[后端]** 当前用户从 `Authentication.getPrincipal()` / `@AuthenticationPrincipal` 取。
- **[后端]** `SessionCreationPolicy.STATELESS`；无状态 API 关闭 CSRF。
- **[后端]** 授权检查在 **Service 层**做（"你是不是这条链的监督者"这类判断），
  不能只靠 Controller 上的路由匹配。
- **[后端]** 放行路径集中在 `SecurityConfig` 的白名单里，禁止散落在各处。

## 5. 配置化，禁止魔法值

- **[后端]** 所有可调参数进配置文件，用 `@ConfigurationProperties` 注入：
  微信 `appid/secret`、模板 id、JWT 密钥与有效期、Redis、邀请码有效期、额度默认值、
  21:00 的 cron、昵称截断长度。
- **[后端]** 业务状态值**必须用 enum**：`RelationStatus`、`GoalStatus`、`EventType`、`ErrorCode`。
  禁止在代码里出现裸的 `0` / `1` / `"完成"` 之类。
- **[后端]** 禁止把配置硬编码在 `@Value` 的私有常量里再散落使用 —— 统一走配置类。
- **[前端]** 禁止把服务端地址、模板 id 写死在页面里；统一从 `config.js` 取。
- 检查：枚举代替魔法值；`@Value` 只允许出现在配置类上。

## 6. 数据库

- **[后端]** **禁止**在 Java 里拼 SQL 字符串。全部走 MyBatis-Plus Mapper 或 XML。
- **[后端]** 表名、列名用**下划线**；实体属性用驼峰；`@TableName` / `@TableField` 显式映射。
- **[后端]** 实体**禁止用 `@Data`**（会生成有副作用的 `equals`/`hashCode`/`toString`）。
  用 `@Getter @Setter @EqualsAndHashCode(callSuper = false)`。
- **[后端]** 事务边界**只在 Service 层**。Controller 不得加 `@Transactional`。
- **[后端]** `@Transactional(rollbackFor = Exception.class)`。
- **[后端]** **所有"扣减/累加"必须用带条件的原子 SQL**（`WHERE remaining_count > 0`），
  禁止"先查后写"。
- **[后端]** Schema 变更**一律走 Flyway 新版本文件**（`V2__xxx.sql`）。
  **禁止修改已发布的迁移文件。**
- **[后端]** 时间列统一 `DATETIME`，业务日期用 `DATE`；时区固定 `Asia/Shanghai`。
- **[后端]** 实体里不写业务逻辑；状态流转放在 Service 或领域方法里。

## 7. 时间与并发

- **[后端]** 使用 `java.time`，**禁止** `new Date()` / `Calendar`。
- **[后端]** 需要"当前时间"的类**注入 `Clock`**，不直接调 `LocalDateTime.now()`。
  → 这样测试能固定时间。
- **[后端]** 到期日计算规则（`max(当前到期日+1, 今天)`）集中在**一个**方法里，不允许散落复刻。
- **[后端]** 幂等：重复提交同一操作不能产生第二次副作用（确认授权靠
  `event.confirmed_at IS NULL` 的条件更新，不靠先查后写）。
- **[后端]** 异步任务必须指定线程池，**禁止**用 `CompletableFuture.runAsync` 的公共 ForkJoinPool。

## 8. 外部依赖（微信）

- **[后端]** 所有微信调用必须有**超时**与**降级**路径。
- **[后端]** 微信推送失败按 `docs/SPEC.md` §5 处理：**不重试、不补偿、不提醒用户**，
  事件留在站内。禁止为此写 outbox 或重试队列。
- **[后端]** 额度在**尝试推送时**扣减，失败**不回补**。禁止改成"成功才扣"。
- **[后端]** 打卡心得**禁止**进微信模板（长度与敏感词）。
- 检查：模板组装处字段长度受控；无 `CompletableFuture.runAsync`。

## 9. 日志

- **[后端]** 用占位符：`log.info("goal={} done", goalId)`。
  **禁止**字符串拼接：`log.info("goal=" + goalId)`。
- **[后端]** 禁止 `System.out.println` / `printStackTrace`。
- **[后端]** 关键业务动作要留痕：打卡、确认授权、额度扣减、推送尝试、21:00 扫描。
- **[后端]** 日志级别：预期内的业务分支用 `warn`/`info`，未预期异常用 `error`。

## 10. 测试（TDD）

- **[后端]** **先写测试再写实现**（Red → Green → Refactor）。任务单里要写明测什么。
- **[后端]** 每个任务**必须**带测试。没测试的任务不予合并。
- **[后端]** 测试分层：
  | 层 | 范围 | 依赖 |
  |---|---|---|
  | 单元测试 | Service / 领域逻辑 | Mockito mock Mapper，无 DB/Redis/网络 |
  | SQL 测试 | 自定义 mapper SQL 的语法、列名、结果映射 | H2（`MODE=MySQL`），跑在默认 `mvn verify` |
  | 集成测试 | 唯一键、原子扣减、并发、事务 | 真 MySQL（`-Pintegration`）；本机没有 Docker，不用 Testcontainers |
  | 接口测试 | 路由、鉴权、响应体 | MockMvc + Spring Security |
- **[后端]** `SQL 测试` 用 H2 只为**不依赖外部服务**。它证明的是"SQL 写对了"，
  **不证明** MySQL 的锁、字符集、`ON UPDATE`、并发语义 —— 那些仍然由集成测试打真库。
  H2 跑不了 Flyway 迁移（V1 有 MySQL 专有的索引注释），表结构在
  `src/test/resources/schema-h2.sql`，**加迁移时记得同步**。
- **[后端]** 测试**禁止**依赖真实时间、真实网络、真实微信；时间用注入的 `Clock`，微信用 mock。
- **[后端]** 测试里**动过 `SecurityContextHolder` 就必须在 `@AfterEach` 清空**。
  它是 `ThreadLocal`，同一个线程里会流到后面的测试类：JWT 过滤器看到"已认证"就跳过解析，
  后面那个"令牌无效应返回 401"的用例会莫名其妙变成 200。
  Controller 测试统一继承 `AbstractControllerTest`（已内置清理 + 限流 mock）。
- **[后端]** 覆盖率门禁（JaCoCo）：整体行覆盖率 ≥ **70%**，
  `service` / `domain` 包 ≥ **85%**。
- **[前端]** 关键页面至少覆盖：打卡页的"没有输入框也不断链（提交时沿用当前标题）"、
  打卡成功进入下一条目标页、接受邀请页的"一次点击同时拉起订阅弹窗"、统一请求的错误分支。

## 11. 注释与命名

- **[后端]** 注释解释**为什么**，不解释**是什么**。不写"设置变量"这种废话注释。
- **[后端]** 注释用中文。
- **[后端]** 领域命名必须与 `GLOSSARY.md` 一致：
  被监督者 / 监督者 / 关系 / 目标链 / 当前目标 / 打卡 / 改期 / 事件 / 评论 / 确认 / 订阅额度 / 推送。
  **禁止**在代码里出现 `targetUser` / `beneficiary` / `authorizer` 这类旧词。
- **[后端]** 方法名用动词短语；布尔值读作肯定句（`isExpired()`、`hasQuota()`）。

## 12. 通用

- 单个方法不超过 **50 行**，单个类不超过 **300 行**。超了就拆。
- 禁止 `// TODO` 留在代码里 —— 要么做掉，要么开任务单并写上任务号。
- 禁止提交编译产物、IDE 配置（`.idea/`）、`.env`、本地日志。
- 提交前必须本地跑通构建与全部测试。

## 13. 输入与滥用防护

防滥用不是"以后再加"的事 —— 它是一层**代码形态约束**，必须现在就固定下来。

### 输入

- **[后端]** 所有外部输入在**入口层**统一校验：必填、长度、枚举范围、格式。
  用 `@Valid` + Bean Validation，对象里的字符串字段标 `@NotBlank` / `@Size(max = …)`。
  **禁止**在 Service 里"边用边判"。
- **[后端]** 每个外部字符串字段都必须有**长度上限**。上限进配置或常量，不写魔法值。
- **[后端]** 批量/集合类参数必须有**条数上限**（如一次拉取的事件条数、批量评论条数）。
- **[后端]** **禁止**把 `openid`、用户标识放进 URL 路径或查询参数
  （会进日志、进浏览器历史、进中间层缓存）。当前用户一律从 `SecurityContext` 取。
- **[前端]** 禁止把 token 写进 URL。token 存 `wx.setStorageSync`，**禁止** `console.log` 打印。

### 限流

- **[后端]** **所有写接口按 `用户 + 接口` 限流**，Redis 滑动窗口计数，阈值进配置。
  没有例外 —— 包括打卡、确认、评论、创建邀请码。
- **[后端]** 接受邀请码的接口额外按 **IP + 邀请码** 限流，防连续枚举。
- **[后端]** 限流失败返回 `429`（新增 `429xx` 错误码段）。

### 不可预测性

- **[后端]** 邀请码、token 密钥等**不可猜测的标识**必须用 `SecureRandom`，
  熵 ≥ 8 字节（≥ 16 个十六进制字符）。
  **禁止**用自增 id、时间戳、`UUID.randomUUID()` 截断、或任何可预测序列。
- **[后端]** 禁止把内部自增 id 暴露给外部作为"资源句柄"之外的凭据。

### 越权

- **[后端]** **任何按 id 取的实体都必须校验归属**：确认请求者是该关系的
  被监督者或监督者，否则 `40301`。这条检查在 **Service 层**，不可省略、不可"上层已经查过了"。
- **[后端]** 列表类接口同样要按当前用户过滤，**禁止**"先查全量再在内存里过滤"。

### 幂等与重放

- **[后端]** 幂等是防重放的第一道防线：重复提交同一操作**不得**产生第二次副作用。
  额度 `+1`、确认、21:00 事件生成，全部用**条件更新**实现，不靠"先查后写"。
- **[后端]** 客户端提交的 `granted` 之类"授权结果"**不可信** —— 它只是前端对微信弹窗结果的转述。
  额度扣减侧必须按**服务端自己的计数**为准。

### 信息泄露

- **[后端]** **禁止**把异常堆栈、SQL 片段、框架内部信息返回给客户端。
- **[后端]** 禁止记录完整请求体。含敏感字段的请求只记白名单字段。
- **[后端]** 错误消息里**禁止**回显用户输入的原文（防日志注入与前端 XSS）。

---

## 14. 环境相关的问题问用户，不要自己找

用户机器上的事，我猜不到，也不该去扫。

- 需要**只在他机器上才有答案**的信息时 —— 某个 exe 装在哪、某个服务/端口在不在、
  某个目录里有没有东西 —— **不要自己全盘搜索**（`Get-ChildItem -Recurse` 这类）。
- 直接给一条能复制的命令，让他跑完把结果贴回来，比如：

  ```powershell
  where.exe redis-cli
  Get-Service | Where-Object Name -like '*redis*'
  ```

- 说白了：**一行命令问他，比我自己找快一个数量级。**
- **问到的答案不要丢**：工具/路径统一记在 `docs/tools.md`。执行中发现了新工具，
  顺手补一行（位置 + 验证命令），下次会话直接查，不用再问。

---

## 合并前自检清单

- [ ] 构造器注入，无字段注入
- [ ] 所有接口返回 `R<T>`，`code`/`message` 齐备
- [ ] 业务异常是 `BusinessException`，错误码来自 `ErrorCode` 枚举
- [ ] 没有硬编码的凭据；日志里没有敏感信息
- [ ] 认证走 Spring Security；授权判断在 Service 层
- [ ] 没有魔法值，状态用 enum，可调项进配置
- [ ] 没有拼字符串 SQL；实体没有 `@Data`；事务只在 Service
- [ ] 扣减类操作用带条件的原子 SQL
- [ ] 没有 `new Date()`；`Clock` 已注入
- [ ] 没有 `CompletableFuture.runAsync`；异步有指定线程池
- [ ] 有测试，且覆盖率达标
- [ ] `mvn -q verify` 通过
- [ ] 领域命名与 `GLOSSARY.md` 一致
- [ ] 外部输入在入口层校验（`@Valid` + 长度/枚举上限）
- [ ] 写接口有限流；邀请码用 `SecureRandom` 且不可枚举
- [ ] 按 id 取的实体都校验了归属（`40301`）；列表按当前用户过滤
- [ ] 没有把 `openid`/token 放进 URL 或日志
