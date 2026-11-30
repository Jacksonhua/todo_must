# 任务清单

> 规则见 [`docs/workflow.md`](./workflow.md) §2。**一个任务 = 一个分支 = 一个提交。**
> 分支名：`task/T-<编号>-<简述>`，从最新 `main` 切出，squash merge 回 `main`。
>
> 本文件是任务单的**仓库内载体**（尚未接入 issue tracker）。开工时把每个任务的
> "背景/验收标准"抄进 tracker，本文件随之更新状态。

## 状态图例

`☐` 未开始 · `◐` 进行中 · `☑` 已完成 · `⊘` 放弃

---

## T-000 开工前必须定下来的三件事（不是任务，是前置决策）

| # | 事项 | 卡住谁 | 备注 |
|---|---|---|---|
| 1 | **部署形态** —— 传统云服务器 vs 小程序云托管 | T-001（要不要写 Dockerfile）、T-018（部署） | 影响 `pom.xml` 与目录结构 |
| 2 | **JAVA_HOME 切到 JDK 17** | 所有后端任务 | 当前指向 JDK 8 |
| 3 | **MySQL 8 + Redis 就位** | T-001 | 或用 Docker |

外加两个**待定的设计口子**（还没 grill 完）：

- 一个被监督者能同时被**几个人**监督？要不要设上限？
- 「改期」能否**同时改目标标题**（只改内容不改日期）？

---

## 阶段 A · 地基

### ☑ T-001 构建骨架与公共设施

**背景** 一切的地基。搭好后应用能启动、能跑测试、覆盖率有门禁。

> **已交付**：`mvn -q verify` 通过，30 个测试，指令覆盖率 88.6%，JaCoCo 门禁生效。
> 集成测试（需要 Docker + Testcontainers）用 `@Tag("integration")` 隔离到 `-Pintegration` profile。
> 附 Dockerfile（多阶段、运行阶段非 root、时区固定 Asia/Shanghai）。
>
> **落地时踩到的坑**：微信 SDK 的 artifactId 是 `weixin-java-miniapp`（不是 `wx-java-miniapp`），
> 最新稳定版 `4.8.6.B`。另外本机 `~/.m2/settings.xml` 把 `central` 全部镜像到阿里云，
> 冷门 artifact 可能没缓存。

**验收标准**
- Given 一个干净克隆，When 执行 `mvn -q verify`，Then 构建通过且 JaCoCo 报告生成
- Given 应用已启动，When 请求任意接口，Then 返回 `{code, message, data}` 结构
- Given 抛出一个 `BusinessException(40401)`，When 请求接口，Then HTTP 404 且 `code=40401`
- Given 一个未预期异常，When 请求接口，Then HTTP 500 且 `code=50000`，响应体不含堆栈

**影响范围**
- 表：无
- 接口：无（仅健康检查）
- 文档：无

**测试要求**
- 单元测试：`R`、`BusinessException`、`ErrorCode`（HTTP status 推导规则）
- 接口测试：`GlobalExceptionHandler` 各分支（MockMvc）

**要点** `pom.xml`、单模块、根包 `com.duotodo`；Flyway 接 `V1__init.sql`；
`Clock` Bean；`SecurityFilterChain` 骨架（先全部放行）；`ErrorCode` 枚举按 `tech-stack.md` §3 落全。

---

### ☑ T-002 登录与 JWT

**背景** 没有登录就没有用户身份，后面所有接口都无从谈起。

> **已交付**：`POST /api/v1/auth/login`、`GET /api/v1/auth/me`。
> 认证走 Spring Security 标准链路（`JwtAuthenticationFilter` → `SecurityContextHolder`），
> 当前用户从 `@AuthenticationPrincipal` 取。
> `mvn -q verify` 通过，累计 52 个测试；service / security / controller 包行覆盖率 100%。
>
> **落地时的关键约束**：
> - `app.jwt.secret` 缺失或短于 256 位 → **构造即失败**，应用起不来（好过带弱密钥对外服务）
> - 过滤器用 `FilterRegistrationBean.setEnabled(false)` 关掉 servlet 容器里的自动注册，
>   只在 Security 过滤器链里跑一次
> - `sys_user` 的唯一键是 `openid`，同一 openid 重复登录**不重复建用户**

**验收标准**
- Given 有效的 `wx.login` code，When 调 `POST /auth/login`，Then 返回 JWT 且用户已入库
- Given 同一个 openid 再次登录，When 调 `POST /auth/login`，Then **不重复建用户**
- Given 携带有效 JWT，When 调任一受保护接口，Then 通过
- Given 携带过期/伪造 JWT，When 调受保护接口，Then HTTP 401 且 `code=40101`
- Given `code2Session` 返回了 session_key，When 登录完成，Then session_key 在 Redis 且**不在 MySQL**

**影响范围**
- 表：`sys_user`（只读 + 插入）
- 接口：`POST /auth/login`、`GET /auth/me`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：`AuthService`（mock `WxMaService`）
- 接口测试：MockMvc + Security filter chain（401 分支）
- 集成测试：`session_key` 只落 Redis（Testcontainers）

**要点** JWT HS256、载荷只放 `userId`、有效期 7 天进配置；密钥走环境变量；
`JwtAuthenticationFilter` 实现 `OncePerRequestFilter`；当前用户从 `SecurityContextHolder` 取。

---

## 阶段 B · 关系

### ☑ T-003 邀请码生成与查询

**背景** 关系是有向的，必须由被监督者发起邀请才能建立。

> **已交付**：`POST /api/v1/relations/invitations`、`GET /api/v1/invitations/{code}`。
> 邀请码用 `SecureRandom` 生成 96 位熵（24 个十六进制字符），撞码自动换码重试。
> 目标标题上限 20 写成 `Constraints` 常量 —— 与 `goal.title` 的 `VARCHAR(20)`、
> 微信 `thing` 字段上限三处一致。
> `mvn -q verify` 通过，累计 68 个测试；service 包行覆盖率 93%。
>
> **限流说明**：邀请码的**枚举防护**（按 IP + 邀请码限流）留到 T-020，
> 本任务先保证**熵足够**（96 位穷举不可行）。

**验收标准**
- Given 已登录用户，When `POST /relations/invitations` 带一个 20 字内的目标，Then 返回邀请码与到期时间
- Given 目标标题 21 字，When 调同一接口，Then HTTP 400 且 `code=40002`
- Given 一个邀请码，When `GET /invitations/{code}`，Then 返回邀请人昵称与目标标题
- Given 邀请码不存在，When 查询，Then HTTP 404 且 `code=40404`
- Given 同一用户连续创建 100 个邀请码，When 超过限流阈值，Then HTTP 429 且 `code=42901`

**影响范围**
- 表：`invitation`
- 接口：`POST /relations/invitations`、`GET /invitations/{code}`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：邀请码**熵**足够（不重复、不含时间戳特征）、目标标题长度校验
- 接口测试：未登录 401、超长 400、限流 429

**要点** 邀请码用 `SecureRandom`，≥ 16 个十六进制字符；有效期只在当天（到今晚 24:00）进配置；
写接口限流（`AGENTS.md` §13）。

---

### ☑ T-004 接受邀请（建关系 + 初始目标 + 额度 +1）

**背景** 接受邀请这一步同时完成三件事：建立有向关系、创建初始目标、给监督者 +1 额度。

> **已交付**：`POST /api/v1/invitations/{code}/accept`。
> 整件事在一个事务里；并发点"接受"靠**邀请码的原子占用**
> （`UPDATE ... WHERE used_by IS NULL`）保证只有一个人能抢到。
> `mvn -q verify` 通过，累计 78 个测试。
>
> **落地时的两个决定**：
> - **状态枚举显式配 TypeHandler**（`RelationStatusTypeHandler` / `GoalStatusTypeHandler`），
>   不用框架的隐式枚举约定 —— 本机没有 MySQL/Docker，DB 映射无法跑集成测试验证，
>   显式写出来才能靠读代码确认对错
> - `relation` 是**复合主键**，MyBatis-Plus 的 `BaseMapper` 不支持 → 这张表走 **XML Mapper**

**验收标准**
- Given 一个有效未使用的邀请码，When 接受且 `granted=true`，Then 关系建立、初始目标创建（到期日=今天）、`remaining_count=1`
- Given 同一个邀请码，When **同一个监督者**再次接受且关系仍在，Then 幂等返回现有关系，不重复加额度/建目标/发事件
- Given 同一个邀请码，When **另一个用户**接受，Then HTTP 409 且 `code=40902`，且**不产生第二条关系**
- Given 邀请码已过期，When 接受，Then HTTP 409
- Given 接受时 `granted=false`，Then 关系仍建立，但 `remaining_count=0`
- Given 接受者自己就是邀请人，When 接受，Then HTTP 422（不能自己监督自己）
- Given 接受后，When 被监督者查询关系，Then 初始目标可见且状态为进行中

**影响范围**
- 表：`invitation`（占用）、`relation`（插入）、`goal`（插入）
- 接口：`POST /invitations/{code}/accept`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：接受逻辑的分支（已用/过期/自我/已存在关系）
- 集成测试：**并发接受同一邀请码只有一个成功**（Testcontainers，唯一键兜底）
- 接口测试：各种失败分支的 HTTP status 与 code

**要点** 整个动作在一个事务里；`relation` 用联合主键，同一对只能有一条；
额度 +1 是**初始额度**，与"评论确认"的 +1 是两回事（后者的幂等规则见 T-013）。

---

### ☑ T-005 我的关系列表

**背景** 首页需要一次性拿到"我在哪些关系里、各自的链和状态"。

> **已交付**：`GET /api/v1/me/relations`，分 `asSupervised` / `asSupervisor` 两组。
> 按当前用户过滤在 SQL 里完成（`relation` 表走 XML Mapper），禁止"先查全量再内存过滤"。
> `mvn -q verify` 通过，累计 86 个测试。
>
> **两处修正**：
> - `daysSinceLastCheckin` 挪到 **`asSupervisor`** 组 —— 它是"对方在这条关系里多久没打卡"，
>   只在我是监督者时才有意义（原来的任务单把它放错组了）
> - **枚举机制统一为 `@EnumValue`**：原先手写的 TypeHandler 只覆盖了实体映射，
>   **查询条件没覆盖** —— MyBatis-Plus 的默认枚举 handler 是 `CompositeEnumTypeHandler`，
>   只有带 `@EnumValue` 的枚举才走码值映射，否则退回"按枚举名"，
>   对着 TINYINT 列会**静默查错**（MySQL 把 `'ACTIVE'` 转成 0）。
>   现在实体映射和查询条件用同一套机制。

**验收标准**
- Given 用户同时是 B 的被监督者和 C 的监督者，When `GET /me/relations`，Then 两类都返回
- Given 我作为被监督者的链已 3 天没打卡，When 查询，Then 返回 `daysSinceLastCheckin=3`
- Given 我作为监督者，When 查询，Then 返回 `remainingCount` 与 `unreadCount`
- Given 关系已解散，When 查询，Then 不返回该关系

**影响范围**
- 表：`relation`、`goal`、`event`（只读聚合）
- 接口：`GET /me/relations`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：聚合逻辑（跨多表拼接、计数正确）
- 集成测试：只返回**当前用户参与**的关系（越权过滤，`AGENTS.md` §13）

**要点** 列表按当前用户过滤，禁止"先查全量再内存过滤"；
`daysSinceLastCheckin` 的算法与"21:00 判定"共用同一个 `Clock`。

---

### ☑ T-006 关系解散

**背景** 关系可以结束，且**必须清零额度**。

> **已交付**：`DELETE /api/v1/relations/{supervisedId}/{supervisorId}`，任一方可调用。
> 状态置为已解散、额度清零、链上还在进行中的目标置为「关系解散终止」；
> **历史事件与打卡记录保留**（是可回看的记录，不是垃圾）。
> `mvn -q verify` 通过，累计 94 个测试。
>
> **两处修正**：
> - **路径改成有序对** `/relations/{supervisedId}/{supervisorId}` —— 一个人可以同时被多个人监督，
>   只给一个 id 无法确定是哪一段关系
> - 目标状态新增 `TERMINATED`（关系解散终止），原先只有「已改期终止」，语义不对。
>   用 **V2 迁移**补列注释，不改已发布的 V1

**验收标准**
- Given 被监督者解散关系，When 调用，Then `status=2`、`remaining_count=0`、链上未完成目标 `status=2`
- Given 监督者停止监督，When 调用，Then 效果同上
- Given 关系已解散，When 再次解散，Then HTTP 409 且 `code=40903`
- Given 非关系成员调用，Then HTTP 403 且 `code=40301`
- Given 解散后，When 查询历史事件，Then **历史事件与打卡记录仍在**

**影响范围**
- 表：`relation`、`goal`
- 接口：`DELETE /relations/{supervisedId}`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：两种身份的权限判定
- 集成测试：额度确实归零；历史记录未被删

---

## 阶段 C · 目标链

### ☑ T-007 当前目标查询与补建

**背景** 打卡页要先拿到"我现在承诺的是什么"。

> **已交付**：`GET /api/v1/relations/{supervisedId}/{supervisorId}/current`、
> `POST /api/v1/relations/{supervisedId}/{supervisorId}/goals`。
> 段内双方都能查；**只有目标归属人（被监督者）能定目标**（40302）。
> `mvn -q verify` 通过，累计 108 个测试。
>
> **顺带重构**：目标标题的请求体抽成共用 DTO `GoalTitleRequest`
> （生成邀请码、创建目标用同一份），原来的 `CreateInvitationRequest` 删除。
> 当前目标查询从 `RelationService` 挪到新的 `GoalService` —— 目标的操作归目标管。

**验收标准**
- Given 关系下有进行中的目标，When `GET /relations/{id}/current`，Then 返回该目标
- Given 关系下没有进行中的目标（链断过），When 查询，Then 返回 `null` 而不是 404
- Given 关系下没有进行中的目标，When `POST /relations/{id}/goals`，Then 创建一个到期日=今天的目标
- Given 关系下已有进行中的目标，When 再调创建，Then HTTP 409

**影响范围**
- 表：`goal`
- 接口：`GET /relations/{supervisedId}/current`、`POST /relations/{supervisedId}/goals`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：补建条件（仅在无进行中目标时）
- 集成测试：同一关系同一时刻只有一条进行中目标

---

### ☑ T-008 打卡事务（完成当前目标 + 接续下一条）

**背景** 产品的核心动作。**链条不可断**是前提。

> **已交付**：`POST /api/v1/goals/{goalId}/complete`。
> 一个事务里做四件事：写打卡记录 → 当前目标置为已完成 → 接上下一个目标 → 产生「完成」事件。
> `mvn -q verify` 通过，累计 128 个测试；`GoalService` / `DueDatePolicy` 行覆盖率 100%。
>
> **两处设计决定**：
> - **到期日规则独立成 `DueDatePolicy`**（`domain` 包）：`max(当前到期日+1, 今天)`，
>   只在一处实现 —— 散落复刻是到期日算错的根源。边界全部有测试：按时打卡 / 当天深夜打卡 /
>   补打过期目标 / 跨月 / 跨年 / 闰年 / 到期日正好等于今天
> - **`nextTitle` 的"必填"是领域规则，不是格式校验**：格式（长度）在 DTO 上校验（40002），
>   "没有下一个目标就不算一次完整的打卡"是业务规则 → Service 里抛 `BusinessException`（42201）
>
> **并发**：并发打卡由 `completion.uk_goal` 兜底 → 翻译成 40901。
> 本任务只写数据，**推送由 T-009 在事务提交后做**。

**验收标准**
- Given 有进行中的目标，When `POST /goals/{id}/complete` 带 `note` 与 `nextTitle`，Then 打卡记录生成、当前目标变为已完成、**新目标被创建**
- Given 下一条目标的到期日，When 打卡完成，Then 等于 `max(当前到期日+1, 今天)`
- Given 目标已到期（前一天）且今天才补打，When 打卡，Then 新目标到期日 = **今天**
- Given `nextTitle` 为空，When 打卡，Then HTTP 422 且 `code=42201`，**不产生任何写入**
- Given `nextTitle` 超 20 字，Then HTTP 400 且 `code=40002`
- Given 目标已完成，When 再次打卡，Then HTTP 409 且 `code=40901`
- Given 目标不属于当前用户，Then HTTP 403
- Given 打卡事务中途抛异常，Then **所有写入回滚**（无孤儿目标）

**影响范围**
- 表：`completion`、`goal`、`event`（完成事件）
- 接口：`POST /goals/{goalId}/complete`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：到期日计算规则的**全部边界**（今天打卡 / 昨天补打 / 跨月 / 跨年）
- 集成测试：事务回滚、唯一键防重复打卡、链上不出现两条进行中目标
- 接口测试：422/400/409/403 各分支

**要点** 打卡与创建下一条目标在**同一个事务**；
到期日计算集中在**一个**方法（`AGENTS.md` §7）；
本任务**不负责推送**（那是 T-009）。

---

### ☑ T-009 额度扣减与微信推送

**背景** 事件产生之后要送到对方微信上。这是整个产品唯一的外发通道。

> **已交付**：`NotifyService` + `EventPushListener`。
> `mvn -q verify` 通过，累计 140 个测试。
>
> **三个关键点**：
> - **额度在【尝试推送时】扣，失败不回补** —— 扣减用带条件的原子 SQL
>   （`WHERE remaining_count > 0`），并发下不为负。服务端计数因此永远 ≤ 微信真实计数：
>   偏高 → 每次推送都 43101、微信推送永久失效；偏低 → 偶尔少推一条（可接受）
> - **推送发生在【事务提交后】** —— `@TransactionalEventListener(AFTER_COMMIT)`，
>   不能出现"微信收到通知但事务回滚了"。`fallbackExecution = true` 让无事务时也能推
> - **模板字段全部截断到 20 字**（微信 `thing` 上限）—— 昵称按**码点**截断，
>   不把 emoji 劈成半个；**打卡心得不进模板**（超长 47003、敏感词 45168）
>
> **微信 SDK 的两个坑**：
> - 超时不能直接设 `HttpClientBuilder`（WxJava 要的是自己的 `ApacheHttpClientBuilder` 包装），
>   得用 `DefaultApacheHttpClientBuilder` 的 setter
> - `setMaxRetryTimes(0)` —— "错过就错过"，SDK 默认的重试只会放大失败

**验收标准**
- Given 有额度且发送成功，When 推送，Then `remaining_count` 减 1、事件 `pushed=1`
- Given 额度为 0，When 推送，Then **不发送**、额度**不变**、事件 `pushed=0`（留在站内）
- Given 发送失败（微信报错），When 推送，Then 额度**已减且不回补**、事件 `pushed=0`
- Given 目标标题 20 字，When 组装模板，Then 模板字段长度合规
- Given 用户昵称 30 字，When 组装模板，Then **截断到 20 字**
- Given 打卡心得含敏感词，When 组装模板，Then **心得不进模板**
- Given 打卡事务提交，When 推送，Then 推送发生在**提交之后**（不出现"推了但事务回滚"）
- Given 并发扣减，When 多线程，Then `remaining_count` **不为负**、不多扣

**影响范围**
- 表：`relation`（额度）、`event`（pushed）
- 接口：无（内部）
- 文档：`docs/SPEC.md` §5

**测试要求**
- 单元测试：模板组装（长度截断、心得不入模板）、扣减分支
- 集成测试：**并发扣减不为负**（Testcontainers，`WHERE remaining_count > 0`）
- 单元测试：推送发生在 `AFTER_COMMIT`（用 mock 验证调用时序）

**要点** 额度在**尝试推送时**扣、失败**不回补**（ADR-0003）；
扣减用带条件的原子 SQL，禁止先查后写；
`@TransactionalEventListener(AFTER_COMMIT)`；
模板 id 与字段名走配置。

---

### ☑ T-010 改期

**背景** "今天真的做不了"必须有出口，否则用户只能假打卡。

> **已交付**：`POST /api/v1/goals/{goalId}/postpone`。
> 旧目标置为「已改期终止」，接上一条新目标，产生一条「改期」事件。
> `mvn -q verify` 通过，累计 150 个测试。
>
> **三个决定**：
> - **改期可以顺便改标题**（不填就沿用旧标题）—— 真实场景是"今天要去医院 → 改成「挂号」"，
>   只改日期表达不了这件事。（这是当初留的一个未决口子，这里定下来并写进文档）
> - **改期事件不发布推送** —— 改了期**不消耗额度、不推送**，只在站内。
>   中性信息，监督者没有可执行的动作，推送只会白烧额度、挤掉真正重要的通知
> - **到期日不能早于今天** —— 领域规则，在 Service 里判（42203），不用 Bean Validation 的
>   `@FutureOrPresent`（它拿系统时间比，不是注入的 Clock，测试里没法固定）

**验收标准**
- Given 进行中的目标，When `POST /goals/{id}/postpone` 指定新日期，Then 旧目标 `status=2`、新目标按新日期创建
- Given 改期，When 完成，Then 产生一条「改期」事件、`pushed=0`、**额度不变**
- Given 改期，When 监督者查询收件箱，Then **能看到**这条事件
- Given 改期到过去的日期，Then HTTP 422
- Given 目标已完成，When 改期，Then HTTP 409

**影响范围**
- 表：`goal`、`event`（改期事件）
- 接口：`POST /goals/{goalId}/postpone`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：新到期日取值规则；**不扣额度**这条
- 集成测试：链上仍只有一条进行中目标

**要点** 改期是**站内事件**，不走推送（`docs/SPEC.md` §2 事件表）。

---

### ☑ T-011 21:00 定时任务

**背景** "你没完成"是这个产品存在的理由。

> **已交付**：`GoalExpiryScheduler`，cron 走配置（`app.schedule.expiry-cron`）。
> 到期日=今天且还在进行中的目标 → 产生「未完成」事件 → 推送监督者。
> `mvn -q verify` 通过，累计 154 个测试。
>
> **两个决定**：
> - **幂等靠捕获唯一键冲突，不用 `ON DUPLICATE KEY UPDATE`** —— 后者的 affected rows
>   在 Connector/J 下语义不确定（`useAffectedRows` 默认值会改变返回值），
>   直接捕获唯一键冲突是确定可靠的
> - **整批不加事务**：一条一条处理、各自提交。顺带的好处是单条失败不拖垮整批；
>   监听器的 `fallbackExecution` 让"没有事务"也能立即推送

**验收标准**
- Given 到期日=今天且未完成的目标，When 21:00 任务执行，Then 产生「未完成」事件并尝试推送
- Given 同一条目标，When 任务**再执行一次**，Then **不产生第二条事件**（幂等）
- Given 多实例部署，When 两个实例同时执行，Then 仍只有一条事件
- Given 目标已完成，When 任务执行，Then 不产生事件
- Given 目标是「改期」终止的，When 任务执行，Then 不产生事件

**影响范围**
- 表：`event`、`relation`（额度）
- 接口：无
- 文档：`docs/SPEC.md` §7

**测试要求**
- 集成测试：**跑两次结果一致**（`event.uk_goal_type` 兜底）—— 这是本任务的核心断言
- 单元测试：扫描条件（`status=0 AND due_date=今天`）

**要点** cron 走配置；时区固定 `Asia/Shanghai`；
用注入的 `Clock` 让测试能固定"今天"。

---

## 阶段 D · 事件与互动

### ☑ T-012 收件箱与事件详情

**背景** 监督者需要一个地方看到"对方完成/没完成"。

> **已交付**：`GET /api/v1/events`、`GET /api/v1/events/{eventId}`、`POST /api/v1/events/{eventId}/read`。
> `mvn -q verify` 通过，累计 168 个测试。
>
> **两个决定**：
> - **只返回"发给我的"事件** —— 按 `supervisor_id = 我` 在 SQL 里过滤，
>   禁止"先查全量再在内存里过滤"。别人的事件一律 403，**不泄露"存在但不是你收的"这件事**
> - **列表里的关联数据批量查**（目标 / 打卡 / 用户各一次）—— 不做 N+1

**验收标准**
- Given 我是监督者且有未读事件，When `GET /events?unread=true`，Then 返回我的未读事件列表
- Given 事件已读，When 再查未读，Then 不返回
- Given 一个属于**别人**的事件 id，When `GET /events/{id}`，Then HTTP 403
- Given 标记已读，When `POST /events/{id}/read`，Then 该事件 `read_at` 被写入
- Given 标记已读，When 查未读数，Then 减 1

**影响范围**
- 表：`event`
- 接口：`GET /events`、`GET /events/{eventId}`、`POST /events/{eventId}/read`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：分页与未读过滤
- 集成测试：越权访问他人事件被拒；列表只含自己的

---

### ☑ T-013 评论与确认（授权 +1 额度）

**背景** "评论完成并确认接收明天的通知"是同一个动作，也是额度唯一的补充来源。

> **已交付**：`POST /api/v1/events/{eventId}/interactions`。
> `mvn -q verify` 通过，累计 175 个测试。
>
> **三个决定**：
> - **评论是流水，不覆盖** —— 同一事件下可以留多条。A 23:30 补打卡后，B 在 21:00 说的那句
>   "你怎么还没做"不该被后来的评论冲掉
> - **确认幂等** —— 用 `AND confirmed_at IS NULL` 的条件更新抢"确认权"，
>   抢到才 +1 额度。**不靠先查后写**（并发下会重复加额度）
> - **拒绝微信授权也能评论** —— 评论照写，只是不加额度

**验收标准**
- Given 事件未确认，When 评论并 `granted=true`，Then 写一条评论、`confirmed_at` 写入、额度 **+1**
- Given 事件**已确认**，When 再次评论并 `granted=true`，Then 额度**不再 +1**（幂等），但评论照常写入
- Given 评论内容超 255 字，Then HTTP 400
- Given 我不是该事件的监督者，Then HTTP 403
- Given 评论一条「未完成」事件，Then 行为与「完成」事件**完全一致**

**影响范围**
- 表：`comment`、`event`（confirmed_at）、`relation`（额度）
- 接口：`POST /events/{eventId}/interactions`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：额度 +1 的幂等（**并发两次确认只加一次**）
- 集成测试：唯一约束 / 条件更新保证幂等
- 接口测试：两类事件行为一致

**要点** 额度 +1 用 `WHERE confirmed_at IS NULL` 的条件更新，**禁止先查后写**；
评论是**流水**（多条），不覆盖。

---

### ☑ T-014 关系事件流（时间线）

**背景** 关系详情页要展示这条链的完整轨迹。

**验收标准**
- Given 一条关系，When `GET /relations/{id}/events`，Then 按时间倒序返回该链全部事件
- Given 我是该关系的被监督者，When 查询，Then **能看到监督者的评论**
- Given 我是该关系的监督者，When 查询，Then 看到同样的事件
- Given 我不是成员，Then HTTP 403
- Given 事件很多，When 分页，Then 正常分页且总数正确

**影响范围**
- 表：`event`、`comment`
- 接口：`GET /relations/{supervisedId}/events`
- 文档：`docs/API.md`

**测试要求**
- 单元测试：时间倒序与分页
- 集成测试：只返回该关系的事件（不串关系）

**交付说明**

- 接口实际是 `GET /relations/{supervisedId}/{supervisorId}/events` ——
  关系身份是**有序对**，只给一个 id 定位不到唯一关系
- 越权检查在 `EventService` 层做（`AGENTS.md` §4：不能只靠路由匹配）
- 事件和评论**一次查完**再按 eventId 分组，不做 N+1
- 前端 `pages/relation/relation` 消费它；T-027 补上了 `isId()` 守卫 ——
  参数拼坏（`supervisorId=undefined`）时直接不发请求，而不是换一个 40003 弹框

---

## 阶段 E · 小程序

> 前端任务同样走 `task/T-<编号>-<简述>` 分支 + squash merge。
> 原生小程序、无构建步骤，用微信开发者工具验证。

### ☑ T-021 视觉系统

**背景** 原生小程序没有 UI 框架，页面各写各的会显得古板、散、不 friendly。

> **已交付**：`app.wxss` 变成设计系统（颜色/圆角/阴影/间距用 CSS 变量定死一处 +
> 通用组件类）；登录/首页/我的/邀请/接受五个页面重刷；`utils/avatar.js` 头像兜底；
> `docs/UI.md` 视觉规范。
> 前端测试：**31/31 通过**。
>
> **三个决定**：
> - **两侧用不同色** —— "我的目标"是品牌靛蓝，"我监督的"是暖橙，
>   一眼分清这个页面最重要的信息结构
> - **头像兜底** —— 大多数人不设微信头像，没头像就显示昵称第一个字 + **稳定**配色
>   （首字按码点取，emoji 不劈成半个）
> - **空态给下一步** —— emoji + 标题 + 解释 + 按钮，不要只写"暂无数据"；
>   断链也要说出来（"链断了 —— 你和 XX 之间还没有当前目标"）

### ☑ T-015 小程序脚手架 + 登录页 + 请求封装

**背景** 前端项目（原生微信小程序，无框架、无构建步骤）。

> **已交付**：`miniprogram/` 下的脚手架、登录页、`utils/`（request / auth / errors / format）、
> 三个 tab 占位页（首页 / 收件箱 / 我的）。
> 前端测试：`node miniprogram/test/index.js` → **10/10 通过**。
>
> **三个决定**：
> - **零依赖测试器** —— 原生小程序没有构建步骤，所以**不引入任何 npm 包**，
>   用 Node 自带的 `node:assert` 写了个极小的测试器。满足
>   `AGENTS.md` 要求的"统一请求的错误分支"必须有测试
> - **错误码 → 用户文案映射放在前端**（`utils/errors.js`）——
>   后端的 `message` 是给开发者看的（会带 id 之类上下文），直接弹给用户不合适
> - **token 只进 storage，不进日志** —— console / toast 都不碰它

**验收标准**
- Given 首次进入，When 调用 `wx.login`，Then 拿到 token 并进入首页
- Given token 已存在，When 启动，Then 静默续用（401 时才重新登录）
- Given 接口返回非 0 code，When 统一请求拦截，Then 弹出**面向用户**的中文提示
- Given 401，When 请求失败，Then 清除本地 token 并跳登录

**影响范围**
- 接口：无
- 文档：无

**测试要求** 统一请求的错误分支；token 存储与清理

**要点** `utils/request.js` 统一封装；禁止页面里直接 `wx.request`（`AGENTS.md` §2）；
服务端地址走 `config.js`；**禁止 console.log 打印 token**。

---

### ☑ T-016 小程序：首页

> **已交付**：`pages/index/index`（首页）、`pages/mine/mine`（我的），
> 以及 invite / checkin / relation 三个**占位页**（T-017~T-019 逐个替换）——
> 先建占位是为了让**每个提交都能跑起来**。
> 前端测试：`node miniprogram/test/index.js` → **17/17 通过**。
>
> **三个决定**：
> - **首页分两组展示**：「我的目标」（我被监督的：对方昵称 + **我的**当前目标 + 到期日 + 去打卡）
>   和「我监督的」（对方昵称 + **对方的**当前目标 + 剩余额度 + 未读数 + "已经 N 天没打卡"）。
>   这正好对应后端 `/me/relations` 的两组
> - **"链断了"要显式说出来** —— `currentGoal` 为 null 时显示"链断了 —— 还没有当前目标"，
>   而不是安静地不显示（对应 ADR-0005：断链必须显式暴露）
> - **结束关系要二次确认**（`wx.showModal`），并说清楚"打卡记录会留着"

**验收标准**
- Given 我有多条关系，When 打开首页，Then 展示"我监督的"与"我被监督的"两组卡片
- Given 对方 3 天没打卡，When 打开首页，Then 显示"对方已 3 天未打卡"
- Given 我是监督者且额度为 0，When 打开首页，Then 显示"提醒次数已用完"
- Given 收件箱有未读，When 打开首页，Then TabBar 显示红点

---

### ☑ T-017 小程序：邀请与接受

> **已交付**：`pages/invite/invite`（写目标 → 生成邀请码 → 复制/分享）、
> `pages/accept/accept`（看邀请详情 → 一次点击接受并授权）。
> 前端测试：**25/25 通过**。
>
> **三个决定**：
> - **接受邀请的【一次点击】里同时拉起订阅弹窗**（AGENTS.md 点名的红线用例）。
>   微信规定订阅弹窗只能由用户点击触发；拆成"先接受、再授权"两步，
>   用户会觉得被要求操作了两次，而且第二步很容易被忘掉
> - **没登录就先把邀请码存下来，登录完自动回去** —— 分享链接打开时用户常常还没登录，
>   直接跳登录页会把邀请码弄丢（`pendingInviteCode`）
> - **拒绝授权也能建立关系**（`granted=false`）—— 关系照样成立，只是没有微信推送，
>   页面要说清楚这一点

**验收标准**
- Given 我点"邀请 TA 监督我"，When 填写目标并提交，Then 生成邀请码并可分享
- Given 监督者点"接受并开启提醒"，When 处理，Then **一次点击**拉起微信订阅弹窗并提交接受
- Given 用户拒绝授权，When 接受，Then 仍然建立关系，但页面提示"对方完成时你只会收到站内提醒"
- Given 邀请码已用过，When 打开，Then 显示明确错误

**要点** `wx.requestSubscribeMessage` **必须在点击回调里调**（`AGENTS.md` §8）。

---

### ☑ T-018 小程序：打卡与改期

> **已交付**：`pages/checkin/checkin`（打卡）、`pages/postpone/postpone`（改期）。
> 前端测试：**40/40 通过**。
>
> **三个决定**：
> - **"下一个目标为空不能提交"做双保险**（AGENTS.md 点名的红线用例）：
>   按钮 `disabled` + 提交时再拦一道，**不依赖 UI 状态**
> - **打卡页的目标信息靠 URL 参数带过来**（`goalId` + `title` + `dueDate`）——
>   后端没有"按 goalId 查单条目标"的接口，而"当前目标"是按**有序对**查的；
>   首页本来就有这些数据，顺手传过去最省事
> - **改期可以顺便改标题** —— "今天要去医院 → 改成「挂号」"，只改日期表达不了这件事。
>   留空则沿用旧标题（传空串，后端会这么处理）
>
> **顺手修了一个会过期的测试**：有个用例把到期日写死成 `2026-11-14`，
> 过了零点就变成"11月14日"而不是"今天" —— 改成相对 `todayKey()` 算 ✓

**验收标准**
- Given 打卡页，When 下一个目标为空，Then **提交按钮不可用**
- Given 打卡成功，When 提交，Then 回到首页且显示新的当前目标与到期日
- Given 目标已过期，When 打开打卡页，Then 提示"已过期，可补打"
- Given 点改期，When 选择新日期，Then 提交成功且首页到期日已更新

---

### ☑ T-019 小程序：收件箱与事件详情

> **已交付**：`pages/inbox/inbox`（收件箱）、`pages/event/event`（事件详情 + 评论确认）、
> `pages/relation/relation`（关系时间线）。
> 前端测试：**46/46 通过**。
>
> **三个决定**：
> - **已经确认过的事件不再弹订阅弹窗** —— 微信的订阅弹窗每次调用都会弹，
>   每条消息都弹一次会把用户逼疯。已确认 → 只评论（`granted=false`）；
>   没确认 → 一次点击里弹窗并提交
> - **未读数放到 tabBar 角标上** —— 打开就知道有没有新消息，不用点进去数
> - **头像配色改成"按昵称哈希"** —— 收件箱的接口没返回对方 id，
>   用昵称作种子才能让**同一个人**在收件箱、时间线、详情里始终是同一个颜色

**验收标准**
- Given 收件箱有事件，When 打开，Then 列出事件并区分"完成/未完成"
- Given 打开事件详情，When 查看，Then 显示对方昵称、目标、**打卡心得**、评论列表
- Given 点"评论并确认"，When 处理，Then 弹出订阅弹窗，成功后额度 +1 并提示
- Given 额度已用完，When 打开，Then 显示站内提示而非微信推送

---

### ☑ T-026 微信昵称与头像

**背景** 用户提的需求：进页面不要让用户手填，直接用微信的昵称头像。

> **已交付**：后端 `POST /api/v1/users/profile` + `POST /api/v1/users/avatar`（上传）；
> 前端登录页**零输入**、「我的」页一键完善（`chooseAvatar` + `type="nickname"`）。
> 后端 199 个测试、前端 50 个测试，全绿。

**关键结论（微信平台限制）**：
- `wx.getUserProfile` / `wx.getUserInfo` **已废弃**，现在只返回匿名数据
- `code2Session` **不返回昵称** —— 后端拿不到，只能靠前端
- 头像昵称填写能力**必须有用户手势**，但 `<input type="nickname">` **自动预填**，用户不用打字

**所以能做到的是"零输入"，不是"无感获取"**：
1. 登录页直接进（昵称默认「微信用户」+ 渐变首字母头像）
2. 「我的」页一键改成微信昵称头像（微信预填，点一下确认）

**两个安全约束**：
- 头像路径必须以 `/uploads/` 开头 —— 否则客户端能塞任意 URL 进来
- 头像文件名用 UUID 重新生成、扩展名走白名单 —— 不保留原始文件名（防路径穿越）

**测试抓到了我自己的一个回归**：重写登录页时把"登录后回到邀请页"那段逻辑弄丢了 ——
「登录前有待接受的邀请码 → 登录完回到邀请页」这条用例直接报红 ✓

**验收标准**

---

### ☑ T-027 真机跑起来之后暴露的四个问题

**背景** 第一次在真机上走完整流程，用户报了四个现象。全部修完。

| # | 现象 | 真正的原因 | 修法 |
|---|---|---|---|
| 1 | 头像不显示 | 服务端返回的是**相对路径** `/uploads/xxx.jpg`，直接塞进 `<image src>` 解析不出来 | 渲染前统一过 `utils/url.js` 的 `absolute()`；保存时仍提交相对路径 |
| 2 | 填任务时输入框太窄 | `.input` 只靠 padding 撑高度，`<input>` 的原生高度把它压扁了 | `.input` 固定 `height: 88rpx`；`textarea.input` 单独放开高度 |
| 3 | 「完成打卡」和「改期」两个按钮看起来叠在一起 | 卡片里竖排的两个按钮之间**没有间距**，主按钮的投影压到了下面那个透明按钮上 | `.card > .btn + .btn { margin-top: 24rpx }` |
| 4 | 点「看动态」弹「格式不对」 | `AsSupervisorView` **没有 `supervisorId` 字段**，前端拼出 `supervisorId=undefined`，后端 `Long` 转换失败 → 40003 | 后端补上 `supervisorId`；前端再加一道 `isId()` 守卫，拼坏就不发请求 |

**顺手修掉的三个隐藏 bug**：

1. `index.wxml` 里写成了 `item.subervisedNickname` / `subervisedAvatarInitial`（多了一个 `u`）——
   「我监督的」卡片上**对方昵称一直是空白**，只是之前没人注意
2. **`JwtService` 的 `Clock` 只作用于签发、不作用于校验** ——
   `Jwts.parser()` 没传 clock，过期判断仍然看真实时间。结果固定时间的测试
   `expiryFollowsConfiguredDays` 在真实日期越过 2026-11-21 之后**自己变红了**。
   这条其实是"测试写法对、实现漏了一半"的典型案例。
3. 前端改期页测试写死了 `2026-11-20`，过了那天就变成"改到过去"——
   改成用 `format.plusDays(todayKey(), 3)` 算。

**教训**：`Clock` 注入必须**签发和校验两侧都传**，只传一边等于没传。

**验收标准**
- Given 用户设置过头像，When 回到首页，Then 头像正常显示
- Given 打开「看动态」，When 数据里没有 supervisorId，Then 不弹错误框
- Given 打卡页，When 看两个按钮，Then 之间有明确间距

---

### ☑ T-028 真机联调的文档（体验版 / 体验成员 / 打开调试）

**背景** 第二轮真机联调卡在"第二个人打不开小程序"上，而且卡了很久。
根因不是代码，是**微信的版本体系没有写在任何地方**：
开发版和真机调试的分享卡片**别人点开一定无效**，必须走体验版 + 体验成员白名单；
体验版又默认强制 HTTPS 合法域名，本地 `http://192.168.x.x:8080` 还要在对方手机上开调试模式。

这类知识"问一次答一次"是浪费 —— 写进 `docs/local-dev.md`。

**交付**
- 新增 `docs/local-dev.md` §5「让别人也能打开（体验版）」
  - 四种版本谁能打开（表格）、为什么分享卡片不带身份
  - 发体验版三步：上传 → 设为体验版 → 加**体验成员**（并强调 ≠ 项目成员）
  - 对方手机上开调试模式的具体路径（「···」→ 开发调试 → 打开调试 → 出现 vConsole）
  - 三个硬前提：同一 Wi-Fi、后端监听所有网卡、Windows 防火墙放行 8080
  - 一张排错决策树，按"打不开 / 白屏 / 网络不太通 / url not in domain list / 登录 503"分流
- §8 常见问题补 5 行，都指向 §5
- `docs/todo.md`：真实链路验证加了前置说明；技术债更新为"头像存本机磁盘"和
  "`/uploads/**` 在白名单"这两条真实存在的债（原来那条"头像存微信侧链接"已经过时）
- 顺手修正 `tasks.md` 里 T-014 的过期状态（早就实现并测过，一直挂着 ☐）

**教训** 排查这类问题时，先问"请求发出去没有"，再问"发出去为什么失败"。
**一条请求都没有 = 死在客户端**（域名校验 / 没开调试模式），
**有请求但红了 = 真的网络问题**。这两个方向的修法完全不同。

---

## 阶段 F · 加固

### ☑ T-020 输入校验与限流加固

**背景** 把 `AGENTS.md` §13 落到代码上。

> **已交付**：`RateLimiter`（Redis 滑动窗口 + Lua 脚本）、`RateLimitInterceptor`（写接口按
> 用户+接口限流）、接受邀请码的 IP+邀请码 枚举防护、全部入参的长度上限校验。
> `mvn -q verify` 通过，累计 185 个测试。
>
> **三个决定**：
> - **滑动窗口用 Lua 脚本保证原子** —— 拆成「清理 → 计数 → 记本次」三条命令的话，
>   并发请求会各自读到清理前的计数一起放行，限流就漏了
> - **key 只用路径、不带查询串** —— 否则 key 的基数会被参数撑爆
> - **限流用 `HandlerInterceptor` 而不是自建过滤器** —— 它做的是限流不是认证，
>   认证仍然一律走 Spring Security 的过滤器链
>
> **踩到的两个坑**：
> - `@WebMvcTest` 的切片白名单里**包含 `HandlerInterceptor`**，所以限流拦截器会被加载，
>   而它依赖的 `RateLimiter`（`@Service`）和 `AppProperties`（靠 `@ConfigurationPropertiesScan`
>   注册，切片里不生效）都被排除了 → 用共享基类 `AbstractControllerTest` 统一 mock
> - **测试里动过 `SecurityContextHolder` 却没清** → 泄漏到后面的测试类，
>   JWT 过滤器看到"已认证"就跳过解析，"令牌无效应 401"的用例变成 200。
>   已写进 `AGENTS.md` §10

**验收标准**
- Given 任意写接口，When 高频调用，Then 触发 `429`
- Given 接受邀请码接口，When 用同一 IP 连续试不同邀请码，Then 触发 `429`
- Given 任意带字符串的入参，When 长度超限，Then HTTP 400 且 code 明确
- Given 任意按 id 取实体的接口，When 请求者非成员，Then HTTP 403

**测试要求** 每个限流点都要有测试（否则限流代码是死的）

---

### ☑ T-029 把凭据从 `application.yml` 里赶出去

**背景** 真机联调时为了"让它先跑起来"，DB 口令、JWT 密钥、微信 AppSecret
被直接写进了 `application.yml` 的默认值（`${DB_PASSWORD:真实口令}` 这种写法）。
功能是通了，但这**正好踩在 `AGENTS.md` §4 的红线上**：凭据不入库，禁止写进提交版本的配置。

最坏的一种写法就是"有默认值" —— 它比写死更难发现：
配置看起来是"支持环境变量注入"的，实际上没有环境变量时**会静默用仓库里那个值**跑起来。

**做法**

1. `application.yml` 里三个秘密项全部改成空默认值：`${DB_PASSWORD:}`、`${JWT_SECRET:}`、`${WX_SECRET:}`
   —— 不设就是启动失败 / 登录 503，而不是悄悄用一个写死的值
2. 新增 `backend/application-local.yml` 放本机真实值。
   这个路径**早就在 `.gitignore` 里**（第 30 行），`git check-ignore` 确认过。
   **故意不放在 `src/main/resources/`** —— 那里会被 Maven 打进 jar，
   等于把凭据发到生产环境。放工作目录只被本地启动读到
3. `spring.profiles.active` 默认值从 `dev` 改成 `dev,local`，这样 `mvn spring-boot:run` 不用多设任何变量。
   `application-local.yml` 不进 jar（没提交），所以生产环境就算忘了设 `SPRING_PROFILES_ACTIVE=prod`，
   也只是拿不到凭据 → 启动失败（fail closed），不会拿到错的值
4. `WX_APPID` 保留默认值 —— 它**不是秘密**，小程序前端 `project.config.json` 里本来就是公开的

**顺手验了一件事**：用 `/cgi-bin/token` 确认了当前 AppSecret **真的有效**
（能换到 access_token）。所以"登录失败"不再有"Secret 是占位值"这个可能，
后面再遇到 503 就该往别处查。这条 curl 也写进了 `docs/local-dev.md` §2。

**遗留（必须记住）**

AppSecret / DB 口令 / JWT 密钥已经进了 git 历史（`8dc3836` 及之后）。
这个仓库**没有 remote、从没推出去过**，所以当前没有外泄面。
但**一旦要开源或推到 GitHub，必须先去微信公众平台重置 AppSecret** ——
删 commit 不算数，历史里还在。已写进 `docs/todo.md` 的 P0。

**验收标准**
- Given 仓库全量 grep，When 搜真实口令/密钥/AppSecret，Then 只命中 `.gitignore` 排除的文件
- Given 不设任何环境变量，When 在 `backend/` 下启动，Then 能起（凭据来自 `application-local.yml`）
- Given 不设任何环境变量，When 在仓库根目录启动，Then **也能起** ——
  `spring.config.import` 同时试 `./application-local.yml` 和 `./backend/application-local.yml`
  （IDEA 的运行配置工作目录未必是模块目录，只认一个路径会莫名其妙启动失败）
- Given 两个位置都没有 `application-local.yml` 且不设环境变量，When 启动，Then **直接失败**
  （实测报 `未配置 app.jwt.secret，拒绝启动`），而不是用某个默认值跑起来
- Given `jar tf`，When 看 jar 内容，Then **没有** `application-local.yml`
- Given 生产 profile，When 启动，Then 只用环境变量 / 配置中心的凭据

**踩到的坑（值得记）**

第一版把 `application-local.yml` 放在了 `src/main/resources/` —— Maven 会把它**打进 jar**。
测试时还差点被骗过去：`java -jar` 起在 8081 上一切正常，但那是因为**旧 jar 里刚好还有一份**，
根本不是从工作目录读的。直到 `jar tf` 看见 `BOOT-INF/classes/application-local.yml` 才发现。

两个教训：
1. **"跑起来了"不等于"按你想的方式跑起来了"** —— 要验"凭据是从哪来的"，不能只看 health 返回 UP
2. 改动配置位置后必须 `mvn clean`，否则 `target/` 里的旧产物会给出错误结论

> ⚠️ 本机 `backend/target/` 里可能还留着**改动之前构建的 jar**（内含凭据）。
> 它是 gitignore 的构建产物，不会进仓库；但**别拿它去做镜像**。
> 停掉后端后跑一次 `mvn clean` 即可清掉
> （8080 上正在跑的实例会占着 `target/tomcat-access.log`，clean 会失败）。

---

### ☑ T-030 头像还是空白：这次是"手机根本没请求那张图"

**背景** T-027 修完头像（相对路径 → 绝对地址）之后，用户报"还是有问题，返回
`url: "/uploads/c2f43da3....jpg"`，但是显示空白"。

**排查过程（这次没靠猜）**

后端开了 Tomcat 访问日志，里面带**来源 IP**。翻 `tomcat-access.2026-11-25.log`：

```
192.168.1.3  POST /api/v1/users/avatar   200   ← 手机：上传成功
192.168.1.3  POST /api/v1/users/profile  200
192.168.1.3  GET  /api/v1/auth/me        200   ← 返回 143 字节，带 avatarUrl
192.168.1.3  GET  /api/v1/me/relations   200
（此后没有任何 /uploads 请求）

127.0.0.1    GET  /uploads/c2f43da3....jpg  200 5150   ← 我的 curl
192.168.1.4  GET  /uploads/c2f43da3....jpg  200 5150   ← 我的 curl
```

结论直接成立：**手机从头到尾没请求过这张图。**

`<image src="/uploads/xxx.jpg">` 在小程序里会被当成**包内本地文件**，
不联网、直接失败、留一个空白圆 —— 所以服务端日志里一条请求都没有。
而 `/auth/me` 明明返回了 avatarUrl、`absolute()` 明明写了却没生效，
只有一个解释：**手机上跑的是 T-027 之前的包**（那版存的是 `draftAvatar`，没过 `absolute()`）。

**所以真正的教训不是"再修一次代码"，是"没有手段区分'代码没改对'和'包没更新'"。**

**这一轮改了什么**

1. **`config.js` 加版本戳** `APP_VERSION` / `BUILD_TIME`，「我的」页底部显示
   `v1.0.5 · 2026-11-25 22:00`。手机上对不上就是旧包，不用再猜
2. **`<image>` 全挂 `binderror`**，失败就退回渐变首字母头像，并把失败地址打到 vConsole。
   永远不留空白圆 —— 空白既难看，又让人以为"头像功能坏了"
3. **`/uploads/**` 的响应头去掉了 `charset`**：
   `server.servlet.encoding.force: true` 会把 `charset=UTF-8` 加到**所有**响应上，
   连 JPEG 都变成 `Content-Type: image/jpeg;charset=UTF-8`。
   图片是二进制，带 charset 是错的；配合 Spring Security 默认的
   `X-Content-Type-Options: nosniff`（"别猜，严格信这个头"），部分客户端会直接放弃解码。
   改成 `force-request: true` + `force-response: false`，JSON 仍然是 UTF-8（RFC 8259 默认）
4. `.avatar-img` 加 `display: block` —— `<image>` 不是"里面放个字母的容器"，
   套 `.avatar` 那套 flex 居中没意义

**验收标准**
- Given 头像加载失败，When 渲染，Then 显示渐变首字母，不留空白圆
- Given 「我的」页，When 看底部，Then 有版本号和构建时间
- Given `/uploads/xxx.jpg`，When 看响应头，Then `Content-Type: image/jpeg`（无 charset）
- Given 接口返回 JSON，When 看响应体，Then 中文正常

**排查手册** 已写进 `docs/local-dev.md` §5.6：**先看访问日志里有没有手机的请求**，
没有就去查包，不要查网络。

---

### ☑ T-031 头像地址改由服务端下发绝对地址

**背景** T-030 确认了：手机上的 `<image src>` 拿到的是**相对路径**时，
小程序会当成包内本地文件 —— 不联网、直接失败、界面一个空白圆，
而且**服务端一条请求都收不到**，从日志看就像"前端没实现这个功能"。

前端在每个页面都记得调一次 `utils/url.js` 的 `absolute()`，这种事迟早会漏
（T-027 修过一次，换个页面又漏）。**"要求所有人永远不忘记"不是可靠的设计。**

**做法** 把拼域名这件事挪到出口，前端不可能忘：

- 库里**仍然存相对路径** `/uploads/xxx.jpg` —— 换域名不作废
- **出口时**用当前请求的 Host 拼成绝对地址：`AvatarUrlResolver.toAbsolute()`
- 没有 HTTP 请求上下文时（单元测试、定时任务）原样返回，不影响既有测试
- 前端回传绝对地址时，`toRelative()` 还原成相对路径再入库（不然换个域名库里全是旧 IP）
- 覆盖所有带头像的响应：`/auth/login`、`/auth/me`、`/users/profile`、
  `/users/avatar`、`/me/relations`、`/invitations/{code}`

**顺手加的一道防护**：路径里出现 `..` 一律按"路径不合法"拒绝（防目录穿越）。

**验证**（真跑起来，用真 Host 请求）

```
GET http://127.0.0.1:8086/api/v1/auth/me
→ avatarUrl: "http://127.0.0.1:8086/uploads/b900efd4....jpg"

GET http://192.168.1.4:8086/api/v1/auth/me      ← 模拟手机走局域网
→ avatarUrl: "http://192.168.1.4:8086/uploads/b900efd4....jpg"

GET http://192.168.1.4:8086/uploads/b900efd4....jpg
→ 200  4648 字节  image/jpeg
```

注意**同一个用户、同一个库里的相对路径**，出来的地址跟着请求的 Host 变 —— 这正是我们要的：
模拟器用 `127.0.0.1`、手机用局域网 IP，谁都不用改配置。

**验收标准**
- Given 用户设过头像，When 任意带头像的接口，Then `avatarUrl` 是绝对地址
- Given 请求来自不同 Host，When 同一个用户，Then 地址跟着 Host 变
- Given 客户端回传绝对地址，When 保存资料，Then 库里存的是相对路径
- Given 路径含 `..`，Then 42209
- Given 没有请求上下文（单元测试），Then 原样返回相对路径，不抛异常

**代价** 响应会依赖 `Host` 头 —— 部署到 Nginx 后面时要保证
`proxy_set_header Host $host`（默认就是），HTTPS 场景还要开
`server.forward-headers-strategy: native`，否则拼出来是 `http://`。

---

### ☑ T-032 登录页不用点了（第一版做成启动页，后被 T-033 彻底删掉）

**背景** 用户："那个『进入页面』不需要，登录成功后直接进入首页。"

以前 `pages/login/login` 是一张**要你点一下「进入」**的卡片 —— 明明 `wx.login` 不需要任何输入，
那一下点击纯属多余。

**第一版** 把登录页改成启动页：`onLoad` 里自动登录 → `switchTab` 首页，界面只剩 logo + 转圈，
失败才露出按钮；`manual=1` 给「退出登录」用。

**但没有解决根本问题**：用户还是"看到一个页面"。见 T-033 —— 直接把页面删了。

---

### ☑ T-033 彻底删掉登录页：打开就是首页

**背景** T-032 之后用户明确说"我不想要这个页面"。那就别要了 —— 一个 300ms 的转圈
本质上还是那个页面。

**做法** 把登录从"一个页面"降级成"请求层的一个前置条件"：

- 新增 `utils/session.js`：`ensureLogin()` 负责拿 token，**并发调用只触发一次 `wx.login`**
  （code 是一次性的，打两次就废一次）
- `utils/request.js`：发请求前如果没有 token，先 `await ensureLogin()` 再发。
  已有 token 时**同步**发送，不多包一层 `then`（否则所有调用方都晚一个微任务）
- 令牌失效（`40101`）不再跳登录页，而是**重登一次 + 重放原请求**，用户完全无感；
  只重放一次，避免死循环
- `app.json` 第一页改成 `pages/index/index`，删掉 `pages/login/`
- `app.js` `onLaunch` 只是"提前开始登录"，不阻塞任何人
- 首页加载态从"加载中…"换成**骨架屏**，首屏失败给一个「重新加载」按钮
  （没有登录页，首屏失败必须自己能恢复，否则是一屏白板）

**顺带删掉的东西**

- `pendingInviteCode` 整条链路 —— 以前是"没登录 → 存邀请码 → 跳登录页 → 登录完回来"。
  现在 `accept` 页的请求会自己等登录完成，不需要中转
- 「我的」页的**退出登录**按钮 —— 小程序的身份就是 openid，退出之后 `wx.login`
  还是同一个人。有登录页时还能靠"手动进入"假装退出，现在这个按钮只会骗人

**现在的冷启动链路**

```
打开 → 首页骨架屏 ┬ 有令牌 → 直接请求 → 渲染
                  └ 没令牌 → wx.login → /auth/login → 继续那个请求
```

**验收标准**
- Given 首次打开，When 进入，Then 直接看到首页（骨架 → 内容），**没有任何登录界面**
- Given 同时三个请求，When 没有 token，Then 只打一次 `/auth/login`
- Given 令牌过期，When 请求，Then 自动重登并重放，用户看不到"登录已过期"
- Given 首屏请求失败，Then 有「重新加载」按钮
- Given 分享卡片进来且未登录，Then 自动登录后直接看到邀请页

**测试** 前端 63 个。测试桩默认预置一个 token（绝大多数用例关心的是"请求发出之后"），
专门测自动登录的用例自己 `auth.clear()`。

---

### ☑ T-034 打卡页两个按钮"有的人手机上"会叠在一起

**背景** 用户："有的手机有的时候，完成打卡和『今天真做不了，改期』按钮重合，但是有的机器上没问题。"

"有的手机有的时候"是这类 bug 的典型特征 —— **代码没错，是布局在某个条件下被撑破了**。

**根因** `.btn` 把高度写死了：

```css
.btn {
  height: 88rpx;
  line-height: 88rpx;
  padding: 0 40rpx;
}
```

这套写法只对**单行标签**成立。一旦标签换行（系统字号调大、屏幕更窄、文案变长），
第二行会溢出 88rpx 的盒子，绘制到按钮外面 —— 正好压到下面那个按钮上。
`.btn-quiet` 是透明背景，所以看起来就是两行字糊在一起。

**改法**

1. `.btn` 改成 `min-height: 88rpx` + `padding: 18rpx 32rpx` + `line-height: 1.35`，
   靠 `display:flex` 居中。标签换行时按钮**自己长高**，不再溢出
2. 竖排按钮用 `.btn-stack` 包一层，间距写在 `.btn-stack > .btn + .btn` 上 ——
   不再依赖 `.card > .btn + .btn` 这种相邻选择器（中间多包一层 view 就失效）
3. 主按钮投影从 `0 10rpx 24rpx` 收到 `0 6rpx 16rpx` —— 投影太重也会让下面那个
   透明按钮看起来"贴在投影里"
4. `.btn-small` 同步改成 `min-height`

**为什么以前"看起来没问题"** 大多数手机上系统字号是默认的，标签一行放得下，
写死的高度刚好够用。字号一调大就露馅。

**回归测试** 新增 `miniprogram/test/style.test.js`（3 个用例），在文本层面守住：

- `.btn` 不能出现写死的 `height`
- `.btn` 不能出现固定 `line-height: NNrpx`
- 打卡页 / 改期页的竖排按钮必须包在 `.btn-stack` 里

（验证过守卫本身有效：把代码改回 `height: 88rpx; line-height: 88rpx` 后，前两条立刻报红）

**验收标准**
- Given 把系统字号调到最大，When 打开打卡页，Then 两个按钮有间距、不重叠，
  标签换行时按钮变高而不是溢出
- Given 任意页面竖排两个按钮，Then 间距由 `.btn-stack` 保证

---

### ☑ T-035 只能打今天的卡；明天的目标只能改、不能提前打

**背景** 用户："当我完成今日打卡后，会填写第二天的目标，但是还是可以继续打卡，继续填写下一天的目标。
这里应该是只能打今天的卡，设置明天的目标，当前无法重复打卡，但可以修改下一天的目标。"

**根因** `GoalService.complete` **完全不看到期日** —— 只校验"是不是我的目标、是不是 ACTIVE"。

于是链条可以这样被顶飞：

```
今天：打卡"背单词" → 新目标"跑步"，到期日 = 明天
同一天：再打卡"跑步" → 新目标"早起"，到期日 = 后天    ← 本该被拦住
同一天：再打卡"早起" → 到期日 = 大后天
```

一天之内连点几次，「每天一个目标」这件事就没了，而且监督者会收到一串"完成"事件。

**改法**

后端：

- `complete` 加一条：`goal.dueDate > today` → `42211（还没到这一天，不能提前打卡）`
- 新增 `POST /goals/{id}/title` + `GoalService.renameGoal`：**只写 title 一列**，
  不动到期日、不产生事件、不推送。打卡后当前目标是"明天那一条"，用它改措辞
- 校验沿用 `getGoal`（不存在 40402 / 不是自己的 40302 / 已完成 40901），空标题 40001

前端：

- 首页「我的目标」里按 `currentGoal.dueDate <= 今天` 算出 `canCheckIn`
- 能打 → 只有「去打卡」
- 不能打 → 一行说明「这份还没到期，到时候再打」+「改一下」
- 点「改一下」→ 卡片内联出一个输入框（不跳页），保存只提交 `{ title }`
- 过期没打的仍然能补打（`dueDate <= 今天` 包含过期），这是原本就有的行为，不能误伤

**为什么前端也要拦** 后端拦是为了数据正确，前端拦是为了**别把按钮亮出来** ——
一个点了必然报错的按钮比没有按钮更糟。

**测试**

- 后端 217 个（新增 9 个）：提前打 → 42211 且一条记录都不写、今天到期可以打（边界）、
  过期可以补打、改标题只写 title、改标题不产生事件、空标题 42202、
  改别人的 40302、改已完成的 40901；接口层 3 个（改标题、空标题、打卡 42211）
- 前端 70 个（新增 4 个）：明天的目标 `canCheckIn=false`、今天/过期 `canCheckIn=true`、
  改标题只提交 `{ title }` 且去首尾空格、空标题不发请求

**验收标准**
- Given 今天已打卡、当前目标到期日是明天，When 看首页，Then 没有「去打卡」，只有「改一下」
- Given 当前目标到期日是今天（或更早），When 看首页，Then 有「去打卡」
- Given 直接调 `/complete` 打明天的卡，Then `42211`，数据库零写入
- Given 改标题，Then 到期日不变、监督者收不到任何事件/推送

---

### ☑ T-036 目标子任务清单（后端）

**背景** 用户：「邀请别人监督我的时候，我要填写我要做的事情，但现在最多只有 20 个字，不太行。
title 最多 20 字，还可以加最多 5 个 todo，每个可以标记重要与否、紧急与否。」

**20 字不是随意定的**：`goal.title` 就是微信订阅消息 `thing` 字段的内容（三处必须一致，
否则推送报 `47003`）。所以标题不能放宽，清单**天然只能站内看**。

**这一版的设计（grilling 后定稿）**

| 决定 | 结论 |
|---|---|
| 挂哪儿 | `goal_item` 挂 `goal`（不是 relation）—— goal 是"某一天"的载体，日历按它聚合 |
| 数量 | 0~5 项，**可选**；每项 ≤20 字 |
| 标记 | 重要 / 紧急 / **每天重复**（每项一个，不是整份清单一个开关） |
| 勾选 | 可勾，但**不产生事件、不推送、不消耗额度**；打卡仍是整条目标一个动作 |
| 勾选权限 | 只有归属人；且只能勾**已到期**的目标（与打卡同一条线，`42211`） |
| 编辑权限 | 只有归属人；**不受日期限制**（明天那份也能改措辞） |
| 监督者 | 只读清单 + 进度，不能勾不能改 |
| 打卡时 | 只复制 `repeat_daily=1` 的项到明天，勾选重置 |
| 改期时 | 整份复制（同一件事往后挪），勾选重置 |
| 排序 | 按插入顺序，**不按重要度自动重排**（自动排会让项在手指底下跳位） |

**接口**

```
GET   /goals/{goalId}                  段内双方可看；返回 canCheckIn / canEditItems / canTickItems
PUT   /goals/{goalId}/items            整体提交（有 id 改、无 id 增、缺席删），保留 done
PATCH /goals/{goalId}/items/{itemId}   { done } —— 只改完成状态
```

`/me/relations` 加了 `itemTotal` / `itemDone`，首页卡片显示「2/5」，**不拉整个清单**
（一条 SQL `GROUP BY goal_id` 拿齐，避免 N+1）。

**顺手做的重构**：抽出 `GoalAccess`（`requireOwnedActive` / `requireMember`），
`GoalService` 和新的 `GoalItemService` 共用一份权限判断 —— 否则迟早出现
"打卡校验了归属、勾选没校验"这种缝。

**测试** 后端 226 个（新增 9 个：明天不能勾、今天能勾、跨目标 itemId → 40406、
监督者改不动、编辑保留 done、打卡只复制重复项、改期整份复制、邀请清单展开全未勾、
进度空输入不查库）。

**真库验证**（Flyway V3 已跑，`duotodo` 库）

```
GET  /goals/13          → canCheckIn/EditItems/TickItems = true/true/true
PUT  /goals/13/items    → 3 项写入成功
PATCH .../items/3       → done=true
PUT  /goals/13/items  by 监督者 → 403 / 40302
GET  /goals/16 (到期 11-29) → canCheckIn=false, canEditItems=true, canTickItems=false
PUT  /goals/16/items    → 成功（编辑不受日期限制）
PATCH .../items/4       → 422 / 42211（不能提前勾）
PUT  6 项               → 400 / 40002
```

> 验证用的清单数据已从开发库删除，没给用户留垃圾。

---

### ☑ T-037 目标留言（后端）

**背景** 用户：「作为我自己设定的目标，我每完成一次可以评价一下；作为监督者，对方设置好目标之后
我就可以在这条目标下写鼓励，任何时候想起来了可以去催他一下。」

**关键区分（这次讨论里最容易混的一件事）**

| | 事件评论 `comment` | 目标留言 `goal_note` |
|---|---|---|
| 挂在哪 | 事件 | 目标 |
| 谁写 | 只有监督者 | **双方** |
| 时机 | 事件发生之后 | 任何时候 |
| 改 `confirmed_at` / 额度 | **会**（+1） | **永不** |
| 推送 | 不推 | 不推 |

用户原话：「评价和确认增加消息数量是挂钩的……日常的评价或留言不应该和那个相关。」
所以留言走**独立接口、独立表**，Service 里根本没有额度相关的依赖 —— 想加额度也没有路径。

**实现**

- `goal_note(id, goal_id, author_id, content, created_at, read_at)`，一条目标一条流，不分项
- `read_at` 一列解决"已读"：一条目标只有两个参与者、一条留言只有一个作者
- 打卡心得同时落一条留言；`completion.note` 照写（事件详情/时间线读它，兼容历史数据），
  **唯一写入方是打卡事务**，不会出现两个真相
- `/me/relations` 加 `unreadNoteCount`（和事件的 `unreadCount` 并列）
- 打开详情页 `POST /notes/read` 批量标记

**接口**

```
GET  /goals/{goalId}/notes          段内双方可看，按时间正序
POST /goals/{goalId}/notes          { content } ≤255 字
POST /goals/{goalId}/notes/read     标记已读
```

**测试** 后端 244 个（新增 8 个）。其中一条是**防回退的关键**：
「写留言绝不碰事件和额度」—— 断言只往 `goal_note` 写了一条，`markRead`（额度相关路径）
一次都没被调用。以后谁想"顺手合并一下评论和留言"，这条会立刻报红。

**真库验证**（Flyway V4 已跑）：双方各写一条 → 各自视角 `mine` 正确 → 36 标记已读
→ `read_at` 只标了对方那条（2 条里 1 条已读）→ `relation.remaining_count` 仍是 0。
验证数据已删除。

### ☑ T-038 子任务清单与留言（前端）

- 首页卡片只留「标题 + 进度 2/5 + 未读留言数」，点卡片进**目标详情页**
  （按用户要求：首页保持干净，自己看和监督者看都是）
- 新页面 `pages/goal/goal`：清单（本人可勾可编辑，监督者只读）+ 留言流 + 打卡 + 改标题
  - 勾选**先改本地再发请求，失败回滚** —— 勾一下要立刻有反馈
  - 明天那份（`canTickItems=false`）**不渲染可点的勾选框**，不是点了再拒绝
  - 清单编辑是"整体提交"：加/删/改文字/切三个标记，最后一次 PUT
- 邀请页可以填 0~5 项，每项三个标记（重要 / 紧急 / 每天）
- 事件详情：**未完成**事件的按钮改成「评论，并继续接收提醒」
  （完成事件仍是「评论并确认」—— 同一个后端动作，两个事件类型配不同的话）
- 首页原来的内联改标题去掉了，逻辑搬到详情页（避免两处改同一个字段）

**前端测试按用户要求这一版不写**，缺口逐条记在 `docs/todo.md`「前端测试缺口」。
前端 68 个既有用例仍全绿。

---

### ☑ T-040 一有清单项 `/me/relations` 就 500：`javaType="int"` 其实是 `Integer`

**背景** 用户报错：

```
Caused by: org.apache.ibatis.reflection.ReflectionException: Error instantiating class
com.duotodo.dto.ItemProgress with invalid types (Long,Integer,Integer) or values (1,3,0).
Cause: java.lang.NoSuchMethodException:
com.duotodo.dto.ItemProgress.<init>(java.lang.Long,java.lang.Integer,java.lang.Integer)
```

**根因** MyBatis 的类型别名里，`int` / `long` 指的是**包装类型**：

```java
registerAlias("int", Integer.class);
registerAlias("long", Long.class);
registerAlias("_int", int.class);     // 原始类型要带下划线
registerAlias("_long", long.class);
```

而 `ItemProgress(Long, int, int)`、`UnreadNotes(Long, long)` 的构造器参数是**原始类型**，
`getDeclaredConstructor(Long, Integer, Integer)` 必然找不到。

最坑的地方是**它只在第一次查到数据时才炸**：结果集为空时 MyBatis 根本不会实例化对象，
所以空库自测、以及 mock 掉 Mapper 的单元测试全都能过。`GoalNoteMapper` 的未读留言计数
（`javaType="long"`）是同一个坑，只是还没被数据触发。

**改法** 两处 `javaType` 改成 `_int` / `_long`，并在 XML 里留注释说明为什么不能写 `int`。

**回归测试** 新增 `MapperResultMapTest`：用真实 MyBatis `Configuration` 解析 mapper XML，
把每个 `<constructor><arg javaType>` 解析出的类型拿去 `getDeclaredConstructor(...)`。
先写测试 → 红（两个 mapper 同时报 `NoSuchMethodException`）→ 改 XML → 绿。
以后再加构造器映射，写错别名会在 `mvn verify` 就拦住，不用等真机。

**真库验证** 用本机 `duotodo` 库跑了一遍：

```
goalItemMapper.progressByGoalIds([1]) → ItemProgress[goalId=1, total=3, done=0]
```

正是报错里那组 `(1, 3, 0)`。

**测试** 后端 246 个，0 失败 0 错误；行覆盖率 96.3%。

---

### ☑ T-041 子任务勾上之后不能取消

**背景** 用户：「被监督者进入任务详情页，可以选择完成子任务，但是完成后又可以取消，这个不合理吧」

**为什么不能取消** 「做完了」是既成事实，不是可以来回拨的开关。允许取消等于允许事后
把清单进度改回去 —— 首页那个「2/5」、打卡记录、监督者看到的东西就全对不上了。

**改法（前后端都拦）**

- 后端 `GoalItemService.setDone`：**只往库里写 `true`，从不写 `false`**。
  取消请求分两种：已完成的 → `40906`（409）；本来就没勾的 → 空操作。
  已完成的再勾一次是**幂等成功**（双击、网络重放都不会报错）。
  不写 false 还有一个关键好处：并发下也不会有请求把刚勾上的又改回去
- 前端 `goal.wxml`：已完成的项压根**不绑** `onTick`，画成实心勾
- 前端 `goal.js`：事件里再兜一层，已完成的直接忽略，请求体只可能是 `{ done: true }`
- 清单底部加一句「勾上就算做完了，不能取消」—— 否则用户会以为点坏了

**测试**

- 后端 3 个（`GoalItemServiceTest`）：已勾的取消 → 40906 且不写库、重复勾幂等、
  没勾的取消是空操作；接口层 2 个（`GoalControllerTest`）：`done=true` 正常返回、
  `done=false` → 409 / 40906
- 前端 5 个（新增 `goal.test.js`）：只提交 `done=true`、已完成的再点不发请求、
  失败回滚、没到期不发请求、模板里可点的框排除了已完成项
  （先红后绿：4 个新用例在改代码前全部失败）

**测试结果** 后端 251 个，0 失败；行覆盖率 96.4%。前端 80/80。

---

### ☑ T-042 首页只留卡片：删掉关系动态页与所有入口按钮

**背景** 用户：首页卡片已经能点进详情，不需要「去打卡」/「看动态」这样的按钮；
关系动态页的内容（完成、21:00 未完成、改期）应该并入日历的"当日详情"。

**结论**

- 首页**两个角色都只保留卡片**，一个按钮都不放，整卡点击 → 目标详情
- 「去打卡」本来就在目标详情页里（清单 → 打卡 → 留言的顺序正好）
- **关系动态页删掉**：它只是"按关系查的事件流"，而监督者的收件箱已经有同样的事件；
  被监督者真正需要的事件评论/确认，计划在日历的当日详情里解决
- 后端 `GET /relations/{a}/{b}/events` 随之删除 —— 日历需要的是"按日期查"，
  不是"按关系查"，不保留没人调用的接口

**同时确认的既有设计**：改期**会新建一条目标**（旧的标 `POSTPONED`，新的 `ACTIVE`）。
因为 `goal` 是"某一天"的载体、`event` 只存 `goal_id`，原地改日期会让历史事件"跟着漂"，
日历上旧日期也会凭空消失。遗留一点：`POSTPONED` 事件还没记"改到哪天"，做日历时要补。

**改动**

- `index.wxml` / `index.js`：卡片去掉「去打卡」「去看看」「看动态」，整卡绑 `onOpenGoal`；
  删 `onCheckIn` / `onOpenRelation`
- 删 `pages/relation/*`、`app.json` 路由
- 删 `RelationController.timeline`、`EventService.relationTimeline`、`RelationEventView`、相关测试
- `docs/API.md` 去掉该接口

**测试** 后端 251 个，0 失败；前端 79 个（删掉 6 个关系页用例，新增 3 个卡片用例）。

---

### ☑ T-043 被监督者也能收到「对方回应」

**背景** 用户：「监督者评论和确认都应该有通知才好」。

以前只有监督者有收件箱（`inbox` 只查 `supervisor_id`），被监督者给出去的反馈是单向的：
打卡 → 监督者评论/确认 → 然后就没有然后了。

**形态**：站内，复用同一个「收件箱」tab，两组：

| 分组 | 谁看 | 内容 |
|---|---|---|
| 等我处理 | 监督者 | 完成 / 未完成 / 改期，等我评论确认 |
| 对方回应 | 被监督者 | 监督者在我事件下的评论和确认 |

点进去都是事件详情，但被监督者是**只读**的：`canInteract=false`，页面不渲染输入框，
后端 `interact` 也仍然只认监督者（`requireSupervisorEvent`）。

**数据**：`event` 加一列 `supervised_read_at`（V6），和监督者的 `read_at` 分开：

- 监督者评论或确认成功 → 重置为 NULL（重新变成未读）
- 被监督者打开详情 → 写当前时间
- 列表条件：`supervised_id = 我` 且（`confirmed_at` 非空 **或** 有评论）

**三个决定**

- **不新建 notification 表**：评论和确认本来就挂在事件上，按事件聚合正好；
  新表只会多一份要同步的状态
- **两个接口而不是一个混合响应**：`/events` 保持原样，新增 `/events/feedback`。
  页面并发拉两个，互不影响
- **排序在 SQL 里做**：`ORDER BY GREATEST(COALESCE(confirmed_at, created_at),
  COALESCE(最新评论时间, created_at)) DESC` —— 按事件创建时间排的话，
  一条刚被评论的旧事件会沉到列表底部

**真库验证**（事务回滚，没留数据）：插入一条带确认 + 评论的事件，
`eventMapper.selectFeedback` 返回 1 条，`supervisedReadAt=null`，
`FeedbackView` 里的监督者昵称、头像、评论都对。

**测试** 后端 259 个（新增 11 个：评论/确认/只读详情/角色越权/已读分列/两个重置分支/
接口层 3 个/空输入不查库），前端 82 个（新增 3 个：两个视角合并、只确认只评论的区分、
只读详情不发请求）。

**顺手拆了两个类**：`EventService` 加完这些就 329 行，超过 300 行的红线。按职责拆成
`EventLookups`（批量补关联行，收件箱和「对方回应」共用）和 `FeedbackService`
（对方回应，视角和收件箱相反）。三个类分别是 240 / 79 / 64 行。

---

### ☑ T-044 默认测试改用内存库（H2）跑真实 SQL

**背景** 用户：「我觉得你测试是不是可以用内存数据库测试呢」。

今天两个 bug（`javaType="int"` 解析成 `Integer`、`selectFeedback` 的 SQL）都是
**mock 掉 Mapper 的单元测试抓不到**的 —— 必须真的查到一行才会炸。之前只能靠临时探针
打本机开发库来验，探针还不能留在仓库里。

**先验证可行性（没猜）**

- `selectFeedback` 这条 SQL 在 H2 `MODE=MySQL` 下能跑：反引号、派生表、
  `GREATEST/COALESCE`、`LIMIT ?` 都支持
- 但 **Flyway 迁移跑不了**：V1 有 MySQL 专有的索引注释
  （`KEY idx_due (...) COMMENT '...'`），H2 报 `expected "USING, ,, )"`
- 已发布的迁移不能改（§6），所以不能"让 H2 吃真实迁移"

**做法**

- 加 `com.h2database:h2`（test scope）
- `src/test/resources/schema-h2.sql`：**最终结构的 H2 版**，只去掉 MySQL 专有装饰
  （字符集、索引注释、`ON UPDATE`），表/列/唯一键/外键都保留
- `AbstractMapperSqlTest`：`@SpringBootTest` + H2 内联属性（`flyway.enabled=false` +
  `spring.sql.init` 建表），负责清库和造数据
- 4 个测试类、17 个用例：清单进度、未读留言、标记已读、最后一次打卡、未读数、
  确认幂等、对方回应的排序/limit、重置已读、标记已推送、关系与额度、邀请码占用
- 全部跑在默认 `mvn verify` 里，不需要 Docker、不需要 MySQL

**反向验证（确认守卫真的有效）**：把 `GoalItemMapper.xml` 的 `_int` 改回 `int`，
`GoalMapperSqlTest` 立刻红，报的是**一模一样**的
`ReflectionException: ... ItemProgress.<init>(Long,Integer,Integer)`。改回来即绿。

**边界（写进 `AGENTS.md` §10）**

H2 只证明"SQL 写对了、列名对了、结果映射对了"。它**不证明** MySQL 的锁、字符集、
`ON UPDATE`、并发语义 —— 唯一键和原子扣减仍然由 `-Pintegration` 那层打真库。

**测试** 后端 276 个（新增 17 个），0 失败，行覆盖率 96.8%。

---

### ☑ T-045 留言输入栏固定在键盘上方

**背景** 用户：「打完字后需要先点一下确认让键盘消失，然后才能点击发送」。

**根因** 不是点击被吞，是发送按钮在 textarea 下面、**被键盘盖住了** ——
点「完成」只是收键盘让按钮露出来。

**做法**

- 留言输入从页面流里抽出来，做成 `position: fixed` 的 `.note-bar`
- `adjust-position="{{false}}"` + `bindkeyboardheightchange`：自己拿键盘高度，
  把整条栏的 `bottom` 顶到键盘上方（发送按钮永远可见）
- 输入框和「发送」同一行，`auto-height`，最高 240rpx；发送按钮收窄到 104rpx
- **发送按钮用 `view` 而不是原生 `button`**：`button` 在小程序里有自己的默认盒模型，
  真机上宽度被撑满过；`view` + `flex: 0 0 104rpx` 是硬保证，剩余空间全给输入框
- `show-confirm-bar="{{false}}"`：去掉键盘上方那栏「完成」（用户反馈多余）
- `fixed`：textarea 在 `position: fixed` 区域里必须显式声明，否则部分机型位置会错
- `confirm-type="send"` + `bindconfirm`：键盘右下角的「发送」也能直接发，
  并以 `e.detail.value` 为准（防止最后一次 input 事件没到）
- 没有用 `hold-keyboard`：文档明确 `textarea` 的 blur 晚于 tap，点发送不会被吞；
  去掉「完成」栏后再 `hold-keyboard` 会让 iOS 上很难收起键盘
- `bindblur` 兜底把 `keyboardHeight` 归零；`onShow` 也重置，从打卡页回来不会停在半空

**测试** 前端新增 3 个：键盘高度抬高/落回、键盘「发送」用实际输入值、
WXML 守固定栏/键盘跟随/`fixed`/无「完成」栏。前端 104/104 通过。

---

### ☑ T-046 打卡不再要求填明天的目标，打完直接进明天那条

**背景** 用户：「打卡页面，当被监督人选择完成打卡时，并没有给第二天子任务啊」
和「打卡页的必填明天的目标是不是可以不要了」。

**现状** 打卡页只有「明天的目标」标题输入；清单只有 `repeatDaily=1` 的项会被复制到明天，
自己没有机会加新项。而且打完卡 `navigateBack()` 回到的是**今天那条已完成的**目标。

**做法（B 方案：复用已有编辑器）**

- 打卡页删掉「明天的目标」输入框和 `canSubmit`；只留心得的 textarea
- 提交时自动把**当前目标的标题**作为 `nextTitle` —— 后端「链不可断」的校验不变，
  只是用户不用再手填一遍
- 打卡成功后 `redirectTo` 到 `nextGoal.id` 的目标详情页：标题、清单都在那页改，
  不用在打卡页再复制第三份清单编辑器
- 顺手修掉「打完卡回到旧目标页」的问题

**测试**

- 前端 3 个：只写心得也能提交（请求里 `nextTitle` 沿用当前标题）、打卡成功进明天目标页、
  WXML 里不再有「明天的目标」输入框；「提交中不重复发」保留
- 后端没改，`mvn -q verify` 不受影响

**注意** 这是**界面行为**变化，API 的 `nextTitle` 仍然必填 —— 没有放松「链条不能断」，
只是把「必须先想好明天叫什么」挪到了打卡之后。`AGENTS.md` §10 的前端测试要求同步改了。

---

### ☑ T-047 21:00 之后补打卡：两个事件要能串起来

**背景** 用户：「21 点发送消息未完成，评论，并继续接收提醒；但如果 21 点之后当天结束之前
完成任务了呢，还是评论并确认吗」。

**事实（不是 bug，是 SPEC 里写明的）**

21:00 写一条 `NOT_COMPLETED`，当晚补打卡再写一条 `COMPLETED` —— 两条都推送、
**两条各自确认**。这是「如实推送」：21:00 那一刻确实没完成，22:10 确实补上了。
额度上也没多给：每次推送消耗 1 次，每次确认 +1 次，两条正好对上。

**但 UI 上有三个 gap**

1. `event.js` 判断的是 `data.type === 'MISSED'`，枚举值是 `NOT_COMPLETED` ——
   所以未完成事件**一直显示「评论并确认」**，设计里的「评论，并继续接收提醒」从没生效过
2. 未完成事件后来被补上了，界面上没有任何标记，监督者会以为这天还是失败的
3. 补打卡的完成事件和正常完成长得一样，看不出是 21 点后补的

**改法（额度模型不变，选 A）**

- 后端 `EventSummaryView` / `EventDetailView` 加 `goalCompletedAt` + `lateCompletion`：
  - `goalCompletedAt` 直接用已经查出来的 `goal.completedAt`（零额外查询）
  - `lateCompletion = 完成事件 && completedAt > dueDate 当天 21:00`
- 前端 `format.eventLabel(type, late)`：补打卡的完成事件显示「补打卡了」
- 收件箱的未完成事件显示「后来补上了 · 11-27 22:10」
- 事件详情同样显示「后来补上了」，按钮文案修正为「评论，并继续接收提醒」

**测试** 后端 280 个（新增 2 个补打卡边界），前端 107 个（新增 2 个：收件箱文案、
未完成按钮文案）。

---

### ☑ T-048 21:00 的未完成事件在补打卡后自动结案

**背景** 用户：「21 点未完成，监督者也没评论并确认；当 22 点完成任务，此时两个通知，该怎么办」。

**结论**

- 21:00 的推送消耗了一次额度；监督者没确认就**不补回**（「宁可少推不可多算」）
- 但那条事件已经**不需要处理**了，不能让它一直占着「等我处理」

**做法**

- `complete` 时，把同一目标下**未确认**的未完成事件标为已读
  （`markMissedReadIfUnconfirmed`，条件更新：`read_at IS NULL AND confirmed_at IS NULL`）
- **不自动确认**：确认 = 拉起微信一次性订阅，必须用户手势；服务端代确认会让
  「库里的额度」和「微信真实授权」脱节
- 前端：标已读后角标只剩完成那条；「后来补上了」继续显示，**评论保留**，
  但按钮从「评论，并继续接收提醒」变成「评论」，`granted` 固定 false
- 后端 `interact` 也加了一道防线：补上后的未完成事件即使传 `granted=true` 也**不确认**
  （防旧客户端 / 重放）

**测试** 后端 283 个（新增 3 个：complete 结案、interact 不确认、H2 SQL 条件更新），
前端 108 个（新增 1 个：补上后只评论、不弹订阅）。

---

### ☑ T-049 收件箱：结案的不再显示「还没确认」，待办要重点标注

**背景** 用户截图反馈两点：

1. 补打卡后自动结案的那条还显示「还没确认」—— 它已经不需要确认了
2. 真正需要处理的那条（补打卡了）不够醒目

**做法**

- `mapEvent` 算出两个状态：
  - `superseded`：未完成 + 目标已补上 → 不用处理
  - `pending`：没确认、没结案、也不是中性的改期记录 → 才是待办
- 底部状态改成四选一：**不用处理 / 已确认 / 待处理 / 不用处理**
- 待办卡片加品牌色边框 + 淡品牌底色，「待处理」用品牌色 pill；
  结案/改期记录用灰色 pill，不再让人误以为要操作
- 角标仍然只算未读（结案那条后端已标已读，所以不占角标）

**测试** 前端 108 个（补打卡用例增加 `superseded` / `pending` 断言）。

---

### ☑ T-050 角标按「待处理」算，并且随时都亮

**背景** 用户：「待处理 其实是感觉有点不明显的；如果有待处理的，收件箱也应该角标通知，
都要明显的让用户知道有事待处理」。

**两个问题**

1. 角标原来只算**未读**：看过了但没确认，角标就没了 —— 可事情还没做
2. 角标只在**打开收件箱**时才更新，没进去就不知道有事

**做法**

- 新增 `GET /events/badge` → `{ pendingCount, feedbackUnreadCount }`
  - `pendingCount`：我是监督者、`confirmed_at IS NULL`、且不是「被补打卡结案」的未完成事件
  - `feedbackUnreadCount`：我是被监督者、`supervised_read_at IS NULL` 且监督者回应过的
- 角标 = 两者之和；**已读但未确认仍然算**
- 刷新时机：App 回到前台、切回首页、收件箱加载、事件详情确认后
  - 没登录时 `badge.refresh()` 直接清零、**不发请求**，保留首页的「微信一键登录」
- 待办卡片更明显：3rpx 品牌色边框 + 品牌底色 + 投影，
  「待处理」从淡色 pill 改成**实心品牌色 pill（白字）**

**测试** 后端 288 个（新增 5 个：service 计数、接口、H2 两条计数 SQL），
前端 112 个（新增 4 个：角标合并/清零/未登录不请求、已读未确认仍进角标）。

---

### ☑ T-051 没配订阅模板时「评论并确认」不生效，待办永远消不掉

**背景** 用户：进入带蓝框的待办事件，点「评论并确认」后没反应，角标还在、事件仍未处理。

**根因** `miniprogram/config.js` 的 `SUBSCRIBE_TEMPLATE_ID` 是空的 →
前端走 `doInteract(false)` → 后端收到 `granted=false` 就**不写 `confirmed_at`** →
待办/角标一直亮着。

这不是只影响开发环境：**用户拒绝订阅授权时也一样**，待办永远消不掉。

**改法** 把「处理完」和「授权额度」拆开：

- 评论/确认都先把事件标成已处理（`confirmed_at`，条件更新，幂等）
- **只有 `granted=true`** 才 `remaining_count + 1`
- `granted=false`（没模板 / 拒绝授权）也清待办，但不加额度 —— 账不会假
- 前端 toast 从「已评论」改成「已处理」；事件详情重新加载后按钮变成「评论」

**测试** 后端 288 个（`interactWithoutGrant` 改为断言「仍会标已处理、但不加额度」），
前端 112 个。

---

### ☑ T-052 新增 `push_log`：每次推送尝试留一行

**背景** 用户问「提醒次数、消息模板、发送记录数据库有没有」。结论是只有
`relation.remaining_count`（当前值）和 `event.pushed`（0/1 标记），失败原因只在日志里。
讨论后决定只补 `push_log`，不动额度模型。

**做法**

- V7 迁移：`push_log(id, event_id, template_id, result, error_code, created_at)`
  - `result`：`SUCCESS` / `FAILED` / `SKIPPED_NO_QUOTA` / `SKIPPED_NO_OPENID`（枚举，`@EnumValue`）
  - 只有 `SUCCESS` / `FAILED` 对应扣了 1 次额度；`SKIPPED_*` 没扣
- `NotifyService` 每个分支写一行：
  - 额度不足 → `SKIPPED_NO_QUOTA`（template_id 为 null）
  - 没 openid → `SKIPPED_NO_OPENID`
  - 微信报错 → `FAILED` + `error_code`
  - 成功 → `SUCCESS` + 当时用的 `template_id`
- **审计是旁路**：日志插入失败只 `warn`，不影响已经发生的推送；`event.pushed` 仍是快查标记
- 没有加 `pushed_at` / `push_error`（避免和 `push_log` 两个真相），
  也没有加 `quota_granted_at` / `quota_log`（用户选 B）

**注意（未解决）**：`confirmed_at` 不区分「处理过」和「加过额度」，所以
`remaining_count` 的 +1 仍然还原不出来；要补的话是另一个任务（`event.quota_granted_at`
或 `quota_log`）。

**测试** 后端 290 个（新增 2 个：`NotifyService` 日志行断言 + 日志写失败不影响推送；
H2 新增 `push_log` 落库/枚举映射；清理顺序补了 `push_log`）。

---

### ☑ T-053 打卡页 / 改期页 / 事件评论栏的键盘跟随

**背景** T-045 只修了目标详情页的留言栏；打卡页、改期页、事件详情的输入还在页面流里，
键盘弹起时底部按钮可能被盖住。

**做法** 统一一套「固定底栏 + 自己跟键盘」：

- `app.wxss` 加公共 `.fixed-actions`（fixed + 阴影 + 安全区 padding）
- 打卡页：留言 textarea 保留在卡片里，`adjust-position=false`；
  「完成打卡 / 改期」移到底部固定栏，`bottom: {{keyboardHeight}}px`
- 改期页：标题 input 同样处理，按钮移到底部固定栏
- 事件详情：评论栏加 `bottom: {{keyboardHeight}}px`、`adjust-position=false`、
  `bindkeyboardheightchange`，和留言栏一致
- 三个页面都用 `bindblur` 兜底把高度归零；页面底部留 padding，内容不会被栏挡住

**顺手更新的文档**

- `docs/todo.md`：MySQL/Redis、Docker、JWT 密钥的勾选状态（早已满足但没勾）；
  前端测试缺口清单标注「部分已覆盖」，删掉已经自动化的两条
- `docs/tasks.md`：MVP 判定里的测试数从 201/55 更新到 290/115

**测试** 前端 115 个（新增 3 个：打卡页/改期页/事件详情的键盘高度抬高与落回）。

---

### ☑ T-054 CI 接到 GitHub Actions + 过期邀请码清理

**背景** `docs/todo.md` P1 里还挂着「CI」和「数据清理」。

**CI**

- 新增 `.github/workflows/ci.yml`：
  - 后端 `mvn -B verify`（JDK 17 + Maven 缓存）
  - 前端 `node miniprogram/test/index.js`（Node 20）
- 默认测试用 H2，**CI 不需要 MySQL / Redis**
- `mvn verify` 里的 `jacoco:check` 就是覆盖率门禁，CI 顺带跑了
- 仓库还没 remote，推上去之后才生效

**过期邀请码清理**

- `invitation` 只删「`used_by IS NULL` 且 `expires_at < now`」的；
  **用过的邀请码是历史，不删**
- `InvitationService.cleanupExpired()`：`@Scheduled(cron = ${app.schedule.invitation-cleanup-cron})`
  + `@Transactional`
- 默认每天 03:00（`application.yml`）
- H2 测试覆盖 SQL：过期未用 / 过期已用 / 未过期 三种，只删第一种

**测试** 后端 292 个（新增 2 个：service 调用 + H2 清理 SQL），前端 115 个。

---

## 阶段 G · 双向通知与连胜契约（2026-11-28 设计）

> 依据：`docs/superpowers/specs/2026-11-28-bidirectional-notification-design.md`（下称**通知设计**）、
> `docs/superpowers/specs/2026-11-28-streak-break-design.md`（下称**连胜设计**）。
>
> 全部 `☐` 未开始。**批次 0** 先做完；批次 1 → 3 按依赖顺序；批次 4 前端可与批次 3 并行；批次 5 收口。
> 一个任务 = 一个分支 = 一个提交，分支名 `task/T-0xx-<简述>`。

#### 迁移编号统一排

两份设计各自写了 V8/V9/V10，会撞车。按下面这张表走（当前最大是 `V7__push_log`）：

| 版本 | 内容 | 来源 |
|---|---|---|
| V8 | `event.receiver_id`、唯一键改 `(goal_id, type, receiver_id)`、收件箱索引 | 通知 §10 |
| V9 | `user_push_quota` 建表 + 按监督者汇总 `remaining_count` 回填 `daily` | 通知 §5.2 |
| V10 | `relation` 加自增 `id` 主键、`generation`、`BROKEN`、连胜四列 | 连胜 §9.1 |
| V11 | `goal` / `event` 加 `relation_id` + 回填 + 换外键 | 连胜 §9.2 |
| V12 | 删 `relation.remaining_count` | 通知 §5.3 |

> V10 必须**先拆掉** `goal` 对 `relation(supervised_id, supervisor_id)` 的复合外键，否则改主键会失败；
> V11 再把 `relation_id` 的外键加回去。这两版是一次原子变更，落在同一个任务里。

#### 拆分时发现 5 个设计没写死的口子

每条都给了建议值，已写进对应任务。**开工前确认**，改起来比改完再返工便宜。

| # | 口子 | 建议 |
|---|---|---|
| G-1 | 断卡、豁免消耗的站内消息用什么载体 | 复用 `event`：新增 `BROKEN(5)`、`IMMUNITY_USED(6)`，`goal_id` 挂当天到期那个目标，唯一键天然幂等 |
| G-2 | `event.supervised_read_at`（被监督者看「对方回应」）和「事件只有一个收件人」冲突 | 保留该列、改名 `counterpart_read_at`，语义收窄为「非收件人的已读标记」，只在监督者确认/评论时使用 |
| G-3 | 监督者没确认算「监督者缺卡」，那断的是谁 | 断整条关系（双方），站内消息写明是谁没履约，不区分惩罚对象 |
| G-4 | 23:59 截止的精确边界 | 结算取 `confirmed_at < 次日 00:00:00`，含 23:59:59 |
| G-5 | 豁免过期要不要发站内消息 | 设计写「可选」，先不做；只做「获得」「消耗」两条 |

---

### ☑ T-055 `push_log` 全量留痕：运行时异常也写一行

**背景** `NotifyService.send` 现在只 catch `WxErrorException`；网络超时、SDK 运行时异常不写
`push_log`，冒到 `EventPushListener` 只打日志。额度已经扣了、审计却是空的。
这是通知设计的 Phase 0 前置，也是 `docs/todo.md` 挂着的技术债。

**验收标准**
- Given 微信返回业务错误，Then `push_log` 一行 `FAILED` + `error_code`
- Given 微信调用抛运行时异常（超时/序列化），Then 一行 `FAILED`、`error_code` 为空，额度不回补
- Given 推送成功，Then 只有一行 `SUCCESS`
- Given 日志表写失败，Then 推送结果不受影响（只 warn）

**影响范围**
- 表：无
- 接口：无
- 文档：`docs/todo.md` 勾掉这条

**测试要求**
- 单元：`NotifyServiceTest` 加「运行时异常 → 一行 FAILED」「异常类型不影响额度扣减」
- 不加集成测试（不涉及 SQL 变更）

**要点** catch 顺序是 `WxErrorException` 在前、`RuntimeException` 在后；本地约定码写在
`PushResult` 旁边的注释里，不要新造枚举值。

> **已交付**（2026-11-28）：`send()` 补 `catch (RuntimeException)` → `FAILED`、`error_code` 留空。
> 异常消息和堆栈**不进 warn**（微信 SDK 的异常可能带请求体，里面是 `openid`），降级到 debug。
> 后端 293 个测试全绿，JaCoCo 门禁通过。

---

### ☑ T-056 四个 ADR：把这次的取舍钉下来

**背景** 通知设计 §15 要求新增 ADR。决策不落 ADR，半年后只能从代码里猜。

**验收标准**
- Given 打开 `docs/adr/`，Then 有 0006~0009 四篇，格式与 0001~0005 一致
- 每篇都有「背景 / 决定 / 代价 / 被否掉的选项」

四篇：

| 文件 | 决定 |
|---|---|
| `0006-quota-is-per-user-and-template.md` | 额度按用户 + 模板，`relation.remaining_count` 退役，解散不清零 |
| `0007-events-have-a-receiver.md` | 事件有唯一收件人，同一事实可以两行 |
| `0008-postpone-is-one-day.md` | 推迟只能 +1 天，服务端算，推送监督者 |
| `0009-broken-relation-is-a-contract-end.md` | 缺卡断关系（不是断链），旧代次只读 |

**影响范围** 只加文档。
**测试要求** 无。

**要点** 0005（`missed-day-breaks-the-chain`）被 0009 部分取代 —— 在 0005 顶部加一行
「链停住仍然成立，但关系现在会断，见 0009」，**不要删 0005**。

> **已交付**（2026-11-28）：`0006`~`0009` 四篇已落库，0005 顶部加了「已被部分取代」的指向。

---

### ☑ T-057 两个模板进配置：`daily` 与 `break`

**背景** 现在只有一个 `app.wechat.subscribe.template-id`，前端只有一个 `SUBSCRIBE_TEMPLATE_ID`。
断卡要用独立模板，两个额度互不相通。

**验收标准**
- Given 只填了 `daily`，Then 启动正常，断卡降级站内、不报错
- Given 两个都空，Then 所有推送降级站内，业务动作照常成功
- Given 前端两个 id 都为空，Then 不弹订阅、不报错（与现状一致）

**影响范围**
- 表：无
- 接口：无
- 文档：`docs/SPEC.md` §5 模板数量、`GLOSSARY.md` 订阅额度

**测试要求**
- 单元：两个 id 各自独立绑定、空值降级
- 前端：`config.js` 导出两个常量；读到空值不调用 `requestSubscribeMessage`

**要点** 用 `Map<String, Subscribe>` + `PushTemplate` 枚举，而不是两个配置字段 ——
`break` 是 Java 关键字，写不成属性名。真实模板 id 仍未申请（`docs/todo.md` P0），本任务只落骨架。

> **已交付**（2026-11-28）：配置键改成 `app.wechat.templates.daily` / `.break`，环境变量
> `WX_TEMPLATE_DAILY_ID` / `WX_TEMPLATE_BREAK_ID`；前端 `config.js` 两个常量，
> `accept.js` / `event.js` 先用 `daily`（五个授权点是 T-071）。**没做旧键兼容** ——
> 项目还没上线，留两套键只会让人写错。后端 296 个测试、前端 116 个测试全绿。

---

### ☑ T-058 额度改成按用户 + 模板（V9）

**背景** 一次性订阅的授权按「用户 + 模板」算，不是按关系。一个人监督 3 个人不该有 3 份额度；
被监督者自己的提醒也需要独立额度。

**验收标准**
- Given 监督者接受邀请且 `grantedDaily=true`，Then 他自己的 `daily` +1
- Given 同一用户监督两条关系，Then 两条推送扣的是同一行 `daily`
- Given `daily = 0` 而 `break = 5`，When 日常推送，Then 不推（`SKIPPED_NO_QUOTA`），`break` 不动
- Given 解散关系，Then 额度不变
- Given 迁移前该监督者 3 条关系共 7 次额度，Then 迁移后 `daily = 7`

**影响范围**
- 表：V9 `user_push_quota(user_id, template_id, remaining_count, updated_at)`，主键 `(user_id, template_id)`
- 接口：`POST /invitations`、`POST /invitations/{code}/accept`、`POST /events/{id}/interactions`
  增加 `grantedDaily` / `grantedBreak`
- 文档：`docs/SPEC.md` §5、`GLOSSARY.md` 订阅额度、`docs/API.md`

**测试要求**
- 单元：+1 / 条件 -1 / 0 不扣 / 两模板互不影响 / 解散不清零
- H2：联合主键、条件扣减 SQL、回填汇总
- 接口：`granted*` 不传或 false 时动作照常、额度不加

**要点** 扣减仍是「尝试即扣、失败不回补」（ADR-0003）。`EventRaised` 加 `receiverId` + `template`；
`RelationMapper.decrementQuota` 退役，换 `UserPushQuotaMapper.decrement(userId, templateId)`。

> **已交付**（2026-11-28）：V9 建表 + 按监督者汇总回填到 `daily`；`UserPushQuotaMapper`
> （`INSERT ... ON DUPLICATE KEY UPDATE` 做 +1、条件扣减、`countOrZero`）；`EventRaised` 带
> `receiverId` + `template`；`RelationView` / `AsSupervisorView` / `InteractionResult` 的
> `remainingCount` 改读**监督者自己的** `daily`；解散不再清零；`RelationMapper` 的两个额度方法删除。
> 接口按设计改名：`/accept` 收 `grantedDaily` + `grantedBreak`，`/interactions` 收 `grantedDaily`，
> `/relations/invitations` 新增两个字段（加在被监督者名下）；前端两个页面同步改。
> 后端 301 个测试、前端 117 个测试全绿，JaCoCo 门禁通过。

---

### ☑ T-059 事件有唯一收件人（V8）

**背景** 收件箱按 `supervisor_id` 过滤，被监督者永远收不到任何东西。要让 21:00 的提醒、
邀请被接受也进收件箱，事件必须带 `receiver_id`。

**验收标准**
- Given 两人各有事件，When 各自拉收件箱，Then 只看到 `receiver_id = 自己` 的
- Given 同一目标同一类型分别给两人写一条，Then 两条能共存
- Given 被监督者那条提醒，When 调 `POST /events/{id}/interactions`，Then 403（不可确认）
- Given 待处理角标，Then 只数 `receiver_id = 我 AND supervisor_id = 我`

**影响范围**
- 表：V8 `receiver_id` + 回填 `supervisor_id` + 换唯一键 + `(receiver_id, read_at, created_at)` 索引
- 接口：`GET /events`、`GET /events/{id}`、`POST /events/{id}/interactions`、未读角标
- 文档：`GLOSSARY.md` 事件、`docs/API.md`

**测试要求**
- 单元：收件箱过滤、角标口径、非收件人不可确认
- H2：唯一键含 `receiver_id`、两条同类型共存
- 接口：越权（别人的事件 → 403/404）

**要点** `Event.supervisedReadAt` 按 **G-2** 处理（改名 `counterpart_read_at`），
**不要顺手删** —— 「对方回应」还在用。

> **已交付**（2026-11-28）：V8 加 `receiver_id`（回填 `supervisor_id`）、唯一键换
> `(goal_id, type, receiver_id)`、**新增** `idx_inbox_receiver(receiver_id, read_at, created_at)`；
> `supervised_read_at` → `counterpart_read_at`；收件箱/未读按收件人过滤，角标加
> `supervisor_id = 我` 排除自提醒；`confirmIfNotConfirmed` 和 `requireSupervisorEvent`
> 都要求「收件人 = 我且我是监督者」，监督者确认不了发给被监督者的那条。
 > 后端 305 个测试、前端 117 个测试全绿。
>
> **真库踩到的坑**（2026-11-29）：原来写的是「把 `idx_inbox` 换成收件人索引」，
> 在 MySQL 上报 1553：`idx_inbox` 是 `fk_event_supervisor` 唯一可用的索引，删掉它外键就悬空。
> 改成保留 `idx_inbox`、另加 `idx_inbox_receiver`。V10 有同类问题（删主键时
> `fk_rel_supervised` 失去索引），已改成主键与新唯一键在同一句 ALTER 里加。
> 回归手段：`backend/scripts/migration-dryrun.ps1` 在临时空库上跑一遍全部迁移。

---

### ☑ T-060 邀请被接受：给被监督者一条通知

**背景** 被监督者发出邀请后什么也收不到，只能自己去刷。这是通知矩阵里唯一一条纯告知的推送。

**验收标准**
- Given 被监督者生成邀请时授权了 `daily`，When 监督者接受，Then 被监督者收到推送 + 收件箱一行
- Given 没授权，Then 只有收件箱一行，业务照常
- Given 同一邀请被接受两次，Then 只写一条事件

**影响范围**
- 表：无（`receiver_id` 已在 T-059 落）
- 接口：`POST /invitations/{code}/accept`
- 文档：`docs/SPEC.md` 通知矩阵、`GLOSSARY.md` 事件类型

**测试要求**
- 单元：事件类型、收件人、扣被监督者的 `daily`
- 接口：接受邀请的响应体不变

**要点** 新增 `EventType.INVITATION_ACCEPTED(4, "已接受")`；`goal_id` 用这次一起创建的初始目标 ——
事件表 `goal_id` 非空，别改成可空。

> **已交付**（2026-11-28）：`accept` 里写事件（收件人 = 被监督者）+ 在事务提交后推送；
> `NotifyService` 的「对方昵称」改成**相对收件人**取（推给被监督者时是监督者的名字）。
> `EventSummaryView` 的 `supervised*` 改名 `counterpart*` —— 一行只有一个收件人，
> 谁看这条「对方」就是另一个人；收件箱前端同步。前端补了「接受了邀请」的类型文案。
> 后端 308 个测试、前端 117 个测试全绿。

---

### ☑ T-061 21:00 改成双向：提醒自己也提醒监督者

**背景** 现在 21:00 只写一条给监督者。该动手的人是被监督者，却收不到任何提醒。

**验收标准**
- Given 今天的目标 21:00 仍未完成，Then 生成两行 `NOT_COMPLETED`：监督者一行、被监督者一行
- Given 两行各自额度够，Then 两人各收一条；不够的那一方降级站内
- Given 任务重复执行或多实例，Then 每个收件人最多一行
- Given 被监督者那一行，When 打开事件页，Then 没有「评论并确认」按钮

**影响范围**
- 表：无
- 接口：无（事件 DTO 已带收件人）
- 文档：`docs/SPEC.md` 通知矩阵、`GLOSSARY.md`

**测试要求**
- 单元：两行、收件人、两条 `EventRaised`、各扣各的额度
- H2：`(goal_id, type, receiver_id)` 挡住重复

**要点** `GoalExpiryScheduler.raiseMissedEvent` 循环两次；`DuplicateKeyException` 要**按行**处理，
不能让第一行冲突把第二行也跳过。

> **已交付**（2026-11-28）：两个收件人各一行（监督者、被监督者自己），`raiseIfAbsent` 按行兜
> `DuplicateKeyException` / `RuntimeException`，一行失败不影响另一行。被监督者那行天然
> 不可确认（`receiverId != supervisorId`）。
> 顺带给 `EventSummaryView` 加了 `actionable`：只有发给监督者的行才是「等我处理」，
> 自提醒在收件箱里不带「待处理」标记。后端 309 个测试、前端 118 个测试全绿。

---

### ☑ T-062 推迟只能到明天（后端 + 改期页）

**背景** 现在改期要选日期。规则收紧成「今天 → 明天」，服务端算。

**验收标准**
- Given 目标到期日 = 今天，When 推迟，Then 新到期日 = 今天 + 1
- Given 目标已过期，When 推迟，Then 同样是今天 + 1，**不是**「原到期日 + 1」
- Given 请求体带 `newDueDate`，Then 42212
- Given 到期日 > 今天，Then 42212
- Given 目标已完成，Then 40901；不是自己的，Then 40302

**影响范围**
- 表：无
- 接口：`POST /goals/{id}/postpone` 去掉 `newDueDate`
- 文档：`GLOSSARY.md` 改期、`docs/API.md`、`docs/SPEC.md`

**测试要求**
- 单元：上面五个分支
- 接口：传了 `newDueDate` 也返回 42212（不能悄悄忽略）

**要点** 新增 `ErrorCode.POSTPONE_ONLY_NEXT_DAY(42212)`；「今天 + 1」只在 `GoalService`
一个方法里算（AGENTS §7），别在 Controller 里再算一遍。

> **已交付**（2026-11-28）：新增 `42212`；新到期日由服务端算 `今天 + 1`；`newDueDate` 保留在
> DTO 里**只为识别老客户端**（传了就 42212，不悄悄忽略）；到期日 > 今天也是 42212。
> 前端改期页同批改掉（去掉 picker、固定文案「改到 11月15日」、请求体只带 `title`）——
> 不一起改的话 `main` 上这个功能会直接断掉。
> 后端 310 个测试、前端 117 个测试全绿。

---

### ☑ T-063 推迟要推送监督者，21 点后自动结案

**背景** 推迟现在只写站内、不推送、不扣额度，收件箱还把它当「不用处理」。
推迟是契约变更，监督者必须知道。

**验收标准**
- Given 21:00 前推迟，Then 监督者收到推送（`daily` 够时）+ 收件箱「待处理」
- Given 21:00 后推迟且已有未确认的「未完成」，Then 那条自动标已读、结案，只留推迟一条待确认
- Given 「未完成」已被确认，Then 不动它
- Given 监督者确认推迟，Then `daily` +1

**影响范围**
- 表：无
- 接口：`POST /goals/{id}/postpone` 的副作用、`GET /events` 的分组
- 文档：`GLOSSARY.md` 改期（「从不推送」要改）、`docs/SPEC.md`

**测试要求**
- 单元：推送一次、额度扣一次、自动结案只动未确认那条
- H2：推迟后两事件的状态

**要点** 代价写进 ADR-0008：21:00 那次推送的 1 次额度不补回（保守模型）。
`EventType.POSTPONED` 的 label 已是「已改期」，模板状态字段直接复用。

> **已交付**（2026-11-28）：改期写事件（收件人 = 监督者）+ 提交后推送；
> 21:00 那条未确认的「未完成」用 `markMissedReadIfUnconfirmed` 自动结案，额度不补回。
> 待处理角标把 `POSTPONED` 算进去；收件箱前端不再把它排除在「待处理」之外。
> 顺手修了个 T-059 留下的坑：改期事件的 `receiver_id` 之前没写，会撞 NOT NULL。
> 后端 310 个测试、前端 118 个测试全绿。

---

### ☑ T-064 关系代次：`relation.id` 主键 + `relation_id` 外键（V10/V11）

**背景** 断卡后同一对关系要能重新开始，历史还得留着。复合主键
`(supervised_id, supervisor_id)` 装不下第二段。

**验收标准**
- Given 迁移后，Then `relation` 有自增 `id` 和 `generation`，旧行 `generation = 1`
- Given 同一对关系只有一条 ACTIVE，Then 唯一键 `(supervised_id, supervisor_id, generation)` 不冲突
- Given `selectByPair`，Then 返回 ACTIVE 那条，没有就 null
- Given 任意目标或事件，Then `relation_id` 指向它所属的代次
- Given 旧代次，Then 它的 `goal/event` 仍按旧 `relation_id` 查得到

**影响范围**
- 表：V10（relation 主键 + `generation/status/streak_count/consecutive_postpones/immunity_expires_at/last_settled_on`）、
  V11（`goal`/`event` 加 `relation_id` + 回填 + 外键）
- 接口：无（`RelationView` 不加字段）
- 文档：`GLOSSARY.md` 关系代次、`docs/SPEC.md`、ADR-0009

**测试要求**
- H2：新主键、唯一键、回填正确
- 集成：并发接受邀请只产生一条 ACTIVE（`-Pintegration`）
- 单元：`selectByPair` 只返回 ACTIVE

**要点** 顺序不能反：V10 先拆 `goal` 的复合外键再改主键，V11 把 `relation_id` 外键加回去。
所有按 pair 查的地方（`EventRaised`、`RelationMapper`、`EventService`、`GoalAccess`）都要过一遍。

> **已交付**（2026-11-28）：V10 拆 `fk_goal_rel` → 换自增 `id` 主键 → 加 `generation` 与连胜四列
> + 唯一键 `(supervised_id, supervisor_id, generation)`；V11 给 `goal`/`event` 加 `relation_id`、
> 按 pair 回填、换成新外键。`RelationMapper.insert` 用 `useGeneratedKeys` 回填 id。
> 按 pair 查询拆成两个方法：`selectByPair`（只取 ACTIVE）和 `selectLatestByPair`
> （解散时要能区分「已解散」和「不存在」）。`goal`/`event` 的 `relation_id` 在
> accept / complete / postpone / 21:00 四处写入，全部从已有的 `goal.relationId` 或 `relation.id` 取，
> 不多查一次库。
> 后端 311 个测试、前端 118 个测试全绿。

> **没验到的**：MySQL 上的 `DROP PRIMARY KEY + ADD AUTO_INCREMENT PRIMARY KEY` 只能真库验，
> H2 跑的是 `schema-h2.sql`。上线前需要在 `duotodo` 库上跑一遍 Flyway 并确认回滚路径。

---

### ☑ T-065 重新建立 = 新代次

**背景** 断卡后重新接受邀请，应该是「新的一段」，不是复活旧的。

**验收标准**
- Given 一对关系 `generation = 1` 且 BROKEN，When 重新接受邀请，Then 新建 `generation = 2`、`ACTIVE`
- Given 新代次，Then 连胜 0、`consecutive_postpones = 0`、赠送 1 张豁免（7 天有效）
- Given 旧代次，Then 状态不变，`goal/event` 仍挂旧 `relation_id`
- Given 已有 ACTIVE，When 再接受一个邀请，Then 409

**影响范围**
- 表：无（列在 T-064 已加）
- 接口：`POST /invitations/{code}/accept`
- 文档：`GLOSSARY.md` 关系代次

**测试要求**
- 单元：generation 计算、初始豁免、已有 ACTIVE 时拒绝
- 集成：并发接受邀请只产生一条 ACTIVE（`-Pintegration`，真 MySQL）

**要点** `generation = MAX(generation) + 1` 用一条 SQL 算，不要先查后写（AGENTS §6）。

> **已交付**（2026-11-28）：`nextGeneration` 是 `SELECT COALESCE(MAX(generation),0)+1`，
> 并发算出同一个值时靠唯一键挡住（后者收到 409，不会再建第二段）；
> 同一对已有 ACTIVE 时直接 42205。新代次连胜/连续推迟归零，送一张 7 天豁免
> （`app.contract.immunity-days`）。后端 313 个测试、前端 118 个全绿。

---

### ☑ T-066 `relation.remaining_count` 退役（V12）

**背景** 额度已经搬到 `user_push_quota`，旧列还留着就是两份真相。

**验收标准**
- Given 全量测试，Then 没有任何代码读写 `relation.remaining_count`
- Given 迁移后，Then 列已删除，`Relation` 实体没有该字段
- Given 解散关系，Then 不执行任何额度清零

**影响范围**
- 表：V12 删列
- 接口：无（`RelationView` 若暴露过额度，一并删）
- 文档：`docs/SPEC.md` §5

**测试要求** 单元：`RelationService` 不再有清零分支；H2 `schema-h2.sql` 同步。

**要点** 纯清理任务，**不改行为**（workflow §2）。必须在 T-058 合并之后单独一版做，便于回滚；
又因为要动 `relation` 表，排在 T-064 之后，避免两次重建主键。

> **已交付**（2026-11-28）：V12 删列；实体、resultMap、insert、H2 schema 同步清掉。
> 接口返回的 `remainingCount` 仍在（读的是 `user_push_quota`），只是不再来自关系表。
> 后端 313 个测试、前端 118 个全绿。

---

### ☑ T-067 00:05 结算任务

**背景** 契约要有人结账。没有结算，连胜、豁免、断卡都是空话。

**验收标准**
- Given 昨天到期、已完成且监督者 23:59 前确认，Then `streak_count + 1`
- Given 昨天没完成也没推迟，Then 被监督者缺卡
- Given 昨天完成/推迟但监督者没确认，Then 监督者缺卡
- Given 同一天跑两次，Then 只结算一次（`last_settled_on`）
- Given 一条关系抛异常，Then 其他关系照常结算，日志留痕

**影响范围**
- 表：`last_settled_on`（T-064 已加）
- 接口：无
- 文档：`docs/SPEC.md` 定时任务表、`GLOSSARY.md` 履约/缺卡

**测试要求**
- 单元：连胜设计 §4 那张表的六种判定各一条
- 集成：幂等（同一天两次）、并发（两实例同时跑）
- H2：`last_settled_on` 条件更新

**要点** `StreakSettlementScheduler`，cron 走 `app.schedule.streak-settlement-cron`
（默认 `0 5 0 * * ?`）。边界按 **G-4**：`confirmed_at < 次日 00:00:00`。
**本任务只判定、只加连胜** —— 豁免在 T-068，断卡在 T-069。

> **已交付**（2026-11-28）：`StreakSettlementScheduler` 每天 00:05 结昨天；
> 判定按上表六种情况，`confirmed_at < 到期日次日 00:00` 才算当天确认。
> 幂等是一句带条件的 UPDATE（`last_settled_on < 结算日`），不是先查后写；
> 单条异常就地记 error，不影响整批。缺卡当前只把连胜归零 —— 豁免与断卡留给后面两个任务。
> 连续第 2 次推迟的判定放在这里（计数就在手里），`T-070` 只剩前端确认弹窗。
> 后端 324 个测试、前端 118 个全绿。

---

### ☑ T-068 豁免：7 天 1 张，自动消耗

**背景** 一次失误就归零，没人敢开始。豁免是唯一的安全垫。

**验收标准**
- Given 连胜到 7/14/21 天，Then 获得 1 张豁免（7 天有效）
- Given 已有一张，When 再到里程碑，Then 只把有效期刷新为 7 天，不叠加
- Given 缺卡且有豁免，Then 自动消耗，连胜继续，写一条站内消息
- Given 缺卡且无豁免，Then 交给断卡判定（T-069）
- Given 豁免满 7 天未用，Then 失效（不发消息）

**影响范围**
- 表：`immunity_expires_at`（T-064 已加）
- 接口：`GET /relations` 带豁免状态
- 文档：`GLOSSARY.md` 豁免

**测试要求**
- 单元：获得 / 刷新 / 消耗 / 过期四个分支
- H2：条件消耗（同一张只能消耗一次）

**要点** 消耗用条件更新 `WHERE immunity_expires_at IS NOT NULL AND immunity_expires_at > now`，
不要先查后写。站内消息按 **G-1** 用 `EventType.IMMUNITY_USED`，**不推微信、不扣额度**。

> **已交付**（2026-11-28）：豁免的消耗/获得/刷新都放进结算那一句带条件的 UPDATE，
> 靠 `last_settled_on < 结算日` 串行化 —— 条件不成立就改不到，不会重复消耗。
> 过期的豁免顺手置空（否则下次会被当成「有」）。`IMMUNITY_USED` 站内消息写失败只 warn，
> 不回滚已经落库的结算。后端 329 个测试、前端 118 个全绿。

---

### ☑ T-069 断卡：关系结束，不是链停住

**背景** 这是整个设计里最重的一条：缺卡即断关系。写错了就是「用户莫名其妙被踢」。

**验收标准**
- Given 缺卡且无豁免，Then `relation.status = BROKEN`，该代次 ACTIVE 目标 `TERMINATED`
- Given 断卡，Then 双方各一条站内消息，写明谁没履约、是否动过豁免
- Given 双方 `break` 额度够，Then 各收一条微信；不够或失败，Then 只留站内
- Given 断卡后，Then 首页「关系已断」+ 重新邀请入口，不参与打卡/收件箱/待处理角标
- Given 旧代次，Then 历史只读可查

**影响范围**
- 表：`RelationStatus.BROKEN(3)`、`EventType.BROKEN(5)`
- 接口：`GET /relations`、`GET /relations/{id}`、首页聚合
- 文档：`GLOSSARY.md` 断卡、`docs/SPEC.md`、ADR-0009

**测试要求**
- 单元：状态流转、目标终止、两条站内消息、`break` 扣减、额度不足降级
- H2：`BROKEN` 枚举映射、只统计 ACTIVE 的查询

**要点** 断卡是定时任务，**不能弹授权**（微信不允许静默请求），`break` 授权只能在 T-071 的点击里拿。
`break` 模板字段需要「谁 / 哪条关系 / 为什么断」，模板未申请前用占位配置，空则降级站内。

> **已交付**（2026-11-28）：结算逻辑抽成 `SettlementService`（整条关系一个事务），
> 定时任务只负责扫描与兜异常 —— 断卡、终止目标、两条消息要么全成要么全不成。
> `breakRelation` 是条件更新（只从 ACTIVE 转），并发下只有一个人断得成功，消息不会发两遍。
> 新增 `EventType.BROKEN`、`BreakReason`（三条原因文案）、`event.reason` 列（V13）。
> 断卡事件走 `PushTemplate.BREAK`，额度不够由 `NotifyService` 自动降级站内。
> 后端 332 个测试、前端 118 个全绿。

---

### ☑ T-070 连续第 2 次推迟 = 缺卡

**背景** 推迟当天算履约，但连着两天推迟就是拖着不动。第 2 天要算缺卡。

**验收标准**
- Given 昨天推迟、今天又推迟，Then 今天按缺卡结算（走豁免/断卡）
- Given 今天正常完成或豁免覆盖，Then `consecutive_postpones = 0`
- Given 今天第 2 次推迟，Then 前端先弹「今天会算缺卡」确认，确认后照常推迟
- Given 用户取消确认，Then 不推迟，什么都不改

**影响范围**
- 表：`consecutive_postpones`（T-064 已加）
- 接口：推迟响应加 `consecutivePostpones`
- 文档：`GLOSSARY.md` 缺卡

**测试要求**
- 单元：+1 / 归零 / 第 2 次的判定
- 前端：确认弹窗与取消分支

**要点** 计数只在**推迟成功**时 +1，只在**结算判定正常完成**时归零 —— 两个动作各一处，别重复加。

> **已交付**（2026-11-28）：后端判定在 `T-067` 就位（结算里第 2 次推迟直接缺卡），
> 这里补前端：目标详情多一个 `consecutivePostpones`，改期页拿到 >=1 就先弹
> 「今天会算缺卡」，点「再想想」什么都不发。后端 333 个测试、前端 120 个全绿。

---

### ☑ T-071 前端：五个授权点（做了 4 个，1 个待接口）

**背景** 授权只能在点击里拿。现在只有两处（接受邀请、评论确认），被监督者从未授权。

**验收标准**
- Given 点「生成邀请码」，Then 一次弹窗申请 `daily` + `break`，两个 `granted` 分别提交
- Given 点「完成打卡」，Then 只申请 `daily`
- Given 点「接受并开启提醒」，Then 申请两个
- Given 点「评论并确认」，Then 只申请 `daily`
- Given 点「我的」页「开启提醒」，Then 申请两个（兜底补授权）
- Given 用户拒绝，Then 动作照常完成、不提示额度
- Given 模板 id 为空，Then 不弹窗、不报错

**影响范围**
- 前端：`pages/invite`、`pages/checkin`、`pages/accept`、`pages/event`、`pages/mine`，
  新增 `utils/subscribe.js`
- 文档：无

**测试要求**
- 前端：五个点的 `tmplIds` 组合、granted 拆分提交、拒绝分支、空 id 分支

**要点** 抽 `utils/subscribe.js` 收口，别在五个页面各写一遍。
`break` 的引导文案要写「断关系时会通知你」，否则用户不知道为什么要开。

> **已交付**（2026-11-28）：新增 `utils/subscribe.js`，一次点击可申请 `daily` / `break` 任意组合，
> 没配模板时立刻返回两个 false（不弹空窗）。已接的四个点：
> 生成邀请码（两个模板）、完成打卡（daily，后端同时补 `grantedDaily` 入参）、
> 接受邀请（T-058 已做）、评论确认（T-058 已做）。
>
> **没做的第 5 个**：「我的」页「开启提醒」需要 `POST /push-quota/grant`，设计里标的是**可选**，
> 后端还没有这个接口。做它是独立的接口 + 限流 + 测试，不混在这个任务里 —— 已记在 T-073 的收口清单。
> 后端 335 个测试、前端 122 个全绿。

> **未真机验证**：`config.js` 里两个模板 id 还是空串，真机上弹窗不会出现。测试覆盖的是
> 「id 配好之后弹窗拿到什么、提交什么」，不是「微信真的弹了」。

---

### ☑ T-072 前端：收件箱分组、首页卡片（断卡卡片见 T-074）

**背景** 收件箱现在只有「待处理 / 不用处理」；被监督者没有入口看「对方回应」。

**验收标准**
- Given 监督者，Then 收件箱「等我处理」含完成 / 未完成 / 推迟
- Given 被监督者，Then 有「消息」分组：邀请被接受、21:00 提醒（无确认按钮）
- Given 首页，Then 卡片显示「连续 N 天」「豁免：有（M月D日到期）/ 无」
- Given 断卡，Then 首页卡片变「关系已断」+ 重新邀请入口
- Given 关系详情，Then 能看到当前代次的连胜、豁免、断卡记录

**影响范围**
- 前端：`pages/inbox`、`pages/index`、`pages/mine`（或关系详情页）
- 文档：无

**测试要求**
- 前端：分组渲染、角标口径、断卡卡片、连胜/豁免文案

**要点** 第二次推迟的确认弹窗放这个任务（依赖 T-070 返回的 `consecutivePostpones`），
不要和 T-071 的授权弹窗叠在一起 —— 一次点击只弹一个窗。

> **已交付**（2026-11-28）：收件箱拆成「等我处理 / 消息」两组（靠服务端的 `actionable` 分，
> 前端不再维护类型表）；消息组会显示 `reason`（断卡原因）。首页卡片加一行
> 「连续 N 天 · 豁免到 X月X日」—— 两个 DTO 各加 `streakCount` / `immunityExpiresAt`。
> 第二次推迟的确认弹窗在 T-070 已做。
>
> **拆出去的**：「断卡后首页显示「关系已断」+ 重新邀请入口」需要后端把 `BROKEN` 的关系也查出来
> （现在 `listMyRelations` 只查 ACTIVE，断卡后关系直接从首页消失），单独开了 **T-074**。
> 后端 335 个测试、前端 123 个全绿。

---

### ☑ T-074 断卡后的首页卡片与重新邀请入口

**背景** T-069 断卡之后，关系从「进行中」变成 `BROKEN`，而首页只查 `status = ACTIVE` ——
卡片会直接消失。用户看到的是「我的关系不见了」，而不是「我断卡了」。

**验收标准**
- Given 我的关系被断卡，When 打开首页，Then 有一张「关系已断」卡片，写明原因和那一代的连胜
- Given 这张卡片，Then 有「重新邀请」入口（生成新邀请码）
- Given 旧代次，Then 只读：不能打卡、不进收件箱待办、不占角标
- Given 重新接受邀请，Then 新代次出现在首页，断卡卡片消失

**影响范围**
- 表：无（`generation` / `status` 都有）
- 接口：`GET /me/relations` 增加 `broken` 列表（或加参数）
- 文档：`docs/SPEC.md` §3 代次、`docs/API.md`

**测试要求**
- 单元：BROKEN 关系出现在结果里、按代次倒序、只返回自己参与的
- 前端：卡片渲染、重新邀请跳转、旧代次不进待办

> **为什么拆出来**：它是「查询 + DTO + 卡片 + 入口」一整套，和 T-072 的列表分组不是一件事，
> 而且依赖 T-069 的 `BROKEN` 语义稳定。混在一起会让 T-072 变成两个任务。

> **已交付**（2026-11-29）：`GET /me/relations` 多返回 `broken` 列表（按代次倒序，只含自己参与的）；
> 首页多一张「关系已断」卡片：对方是谁、第几代、断之前连胜几天、一个「重新邀请」按钮。
> 只查 `BROKEN`，不含手动解散 —— 解散是主动行为，用户知道发生过什么；断卡是系统判的，必须解释。
> 后端 336 个测试、前端 124 个全绿；**迁移已在真 MySQL 上跑通（V8~V13）**。

---

### ☑ T-073 文档收口与全量回归

**背景** 这次改动和 `SPEC.md` / `GLOSSARY.md` / `API.md` 大面积冲突（通知设计 §15 列了 6 处）。
逐任务改完还要对一遍。

**验收标准**
- Given 搜 `remaining_count`，Then 只在迁移历史里出现
- Given 搜「改期」/「推迟」，Then `GLOSSARY.md` 不再写「从不推送、不消耗额度」
- Given 打开 `docs/SPEC.md` §5 / §8.5，Then 额度按用户 + 模板、解散不清零
- Given 打开 `docs/API.md`，Then 每个改过的接口都对齐
- Given `mvn -q verify` + `node miniprogram/test/index.js`，Then 全绿，覆盖率仍达标

**影响范围** 纯文档 + 回归。
**测试要求** 无新增，跑全量。

> **已交付**（2026-11-28）：
> - `docs/SPEC.md`：通知矩阵（含断卡 / 豁免）、额度按用户 + 模板、结算判定表、豁免规则、断卡规则
> - `GLOSSARY.md`：新增「推送模板」「关系代次」「豁免」「断卡」，改写「事件」「改期」「订阅额度」
> - `docs/API.md`：`granted*` 字段、`receiver_id` 过滤、`actionable`、`reason`、`consecutivePostpones`、
>   改期不再收日期、解散不清零
> - `docs/tech-stack.md` / `docs/todo.md`：唯一键和额度表的旧说法改掉
> - `docs/todo.md`：阶段 G 状态 + 两条未完成的真机验证（迁移、模板 id）
>
> 全量回归：`mvn verify` 335 个测试、`node miniprogram/test/index.js` 123 个，
> JaCoCo 门禁通过。

---

#### 依赖关系

```
批次 0  T-055 ──► T-056

批次 1  T-057 ──► T-058 ──┬─► T-059 ──┬─► T-060
                          │           └─► T-061
                          └─► T-066（V12 还要求 T-064 已合）

批次 2  T-062 ──► T-063（后端推迟，和关系重构互不依赖）

批次 3  T-064 ──┬─► T-065（新代次）
                ├─► T-066（V12 删列）
                └─► T-067 ──► T-068 ──┬─► T-069（断卡）
                                      └─► T-070

批次 4  T-071 ──► T-072

批次 5  T-073（全部之后）
```

**关键路径**：`T-055 → T-057 → T-058 → T-059 → T-064 → T-067 → T-068 → T-069 → T-073`

**建议切法**（每批合完都能独立演示一件事）：

| 批次 | 任务 | 能演示什么 |
|---|---|---|
| 1 | `T-055` `T-057` `T-058` | 额度换成「按用户 + 模板」，解散不清零 |
| 2 | `T-059` `T-060` `T-061` | 被监督者第一次收到提醒和「已接受」通知 |
| 3 | `T-062` `T-063` | 推迟只能到明天，且监督者会收到推送 |
| 4 | `T-064` `T-065` `T-066` `T-067` `T-068` `T-069` `T-070` | 契约闭环：连胜、豁免、断卡、重新开始 |
| 5 | `T-071` `T-072` `T-073` | 前端五个授权点 + 收件箱分组 + 文档对齐 |

#### 阻塞与风险

- **模板 id 未申请**：`T-057` 只能落骨架；`T-060` / `T-061` / `T-063` / `T-069` 的微信推送
  只能用 mock 验，真机验证等模板下来（`docs/todo.md` P0）
- **真 MySQL 未就位**：`T-065` / `T-064` / `T-067` 的并发用例需要 `duotodo_test` + `-Pintegration`
- **`relation` 主键重构是全套里风险最高的一步**：迁移前先备份，`T-064` 单独一版，
  不和业务改动混；`T-066` 又要动同一张表，排在它后面
- **`T-063` 少补 1 次额度**：21:00 那次推送的额度不回补，是刻意的保守选择（ADR-0008），
  不是 bug —— 别在实现时"顺手修好"

---

## 依赖关系与建议顺序

```
T-001 ──► T-002 ──► T-003 ──► T-004 ──► T-005
            │                    │         └─► T-006
            │                    ▼
            │                  T-007
            │                    ▼
            │                  T-008 ──► T-009
            │                    │         │
            │                    ▼         ▼
            │                  T-010     T-011
            │                    │
            └────────────────────┴──► T-012 ──► T-013 ──► T-014
                                                     │
                                          T-015 ───┴──► T-016 ──► T-017 ──► T-018 ──► T-019
                                                                                       │
                                                                                 T-020
```

**关键路径**：`T-001 → T-002 → T-003 → T-004 → T-008 → T-009 → T-011`
（这条链打通，"完成 + 未完成 + 通知"的核心闭环就成立了，MVP 的价值已可演示）

**建议**：前 4 个后端任务（T-001 ~ T-004）做完就能跑通"两个人建立关系"。
小程序的 T-015 可以与 T-005 并行（它只需要 T-002 的接口）。

---

## MVP 完成判定

- [ ] 核心闭环可跑通：建关系 → 定目标 → 打卡 → 对方收到微信推送 → 对方评论并确认 → 额度 +1
- [ ] 21:00 未完成能推送对方
- [ ] 额度耗尽时降级站内且**不丢事件**
- [x] 小程序页面全部可用（10 个页面）
- [x] `mvn -q verify` 通过，覆盖率达标（292 个后端测试）
- [x] `node miniprogram/test/index.js` 通过（115 个前端测试）
- [ ] `AGENTS.md` 全部红线通过自检

> **当前差距**：前三条都是"两台手机 + 真 AppSecret + 真模板 id"才能验的，
> 现在缺的是**环境**不是代码 —— 见 `docs/todo.md` 的 P0。
> 第 4 条已经做到 10 个页面全通（T-027 修完真机暴露的 4 个问题）。
