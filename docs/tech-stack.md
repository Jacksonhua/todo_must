# 技术约束

> 配套：`AGENTS.md`（行级红线）、`docs/workflow.md`（开发流程）。
> 本文件规定**用什么**和**怎么说话**，红线规定**怎么写**。

## 1. 技术栈

### 后端

| | 选型 | 版本 | 说明 |
|---|---|---|---|
| 语言 | Java | **17**（LTS） | 本机已有 `C:\Program Files\Java\jdk-17` |
| 框架 | Spring Boot | 3.3.x | Web / Validation / Data-Redis / Security / Actuator |
| 持久层 | MyBatis-Plus | 3.5.x（spring-boot3-starter） | 不用 JPA/Hibernate（见 §4） |
| 数据库 | MySQL | 8.0 | `utf8mb4` / `Asia/Shanghai` |
| 迁移 | Flyway | Boot 托管 | 迁移文件 `backend/src/main/resources/db/migration/V*__*.sql` |
| 缓存 | Redis | 7.x | `session_key`、读缓存、限流 |
| 微信 | WxJava（`com.github.binarywang:weixin-java-miniapp`） | 4.8.6.B | code2Session / 订阅消息 |
| 对象存储 | 火山引擎 TOS SDK（`com.volcengine:ve-tos-java-sdk`） | 2.9.x | 头像文件，见 ADR-0011 |
| 令牌 | JJWT | 0.12.x | HS256 |
| 构建 | Maven | 3.9+ | 多模块？**否，单模块**，MVP 阶段不拆 |
| 测试 | JUnit 5 + Mockito + H2（MySQL 模式） | Boot 托管 | 分层见 `AGENTS.md` §10 |

**固定约束**：
- 单模块 Maven 工程，根包 `com.duotodo`。
- 依赖版本由 `pom.xml` 里的 `dependencyManagement` 统一管理，**不引入 BOM 之外的版本号散落**。
- 禁止引入未在本文档登记的运行时依赖（新增要先进本文档）。

### 前端

| | 选型 |
|---|---|
| 形态 | **原生微信小程序**（不用 uni-app / Taro / mpvue） |
| 语言 | JavaScript（ES2020），无 TypeScript，无构建步骤 |
| 状态 | 全局 `app.globalData` + 各页 `data`，**不引入状态管理库** |
| 请求 | `utils/request.js` 统一封装 |
| UI | 原生组件 + `wxss`；**不引入第三方 UI 库** |
| 测试 | **零依赖**：`node:assert` + 极小测试器（`miniprogram/test/index.js`），**不引入 npm 包** |
| 配置 | `config.js` 统一放后端地址、模板 id 等；**页面里不写死地址** |

### 基础设施

- MySQL 8.0、Redis 7 —— 本地 Docker 或直接安装。
- 部署形态**待定**（见 §5）。

---

## 2. 协议选型

### 传输与应用协议

| 项 | 选型 | 理由 |
|---|---|---|
| 传输 | **HTTPS**（TLS 1.2+） | 小程序强制要求，域名需备案并配置到"request 合法域名" |
| 应用协议 | HTTP/1.1 + **JSON**（UTF-8） | 小程序 `wx.request` 原生支持；**不上 gRPC/protobuf**（小程序无 gRPC 客户端） |
| 资源风格 | REST，`/api/v1/{资源}` | 资源层级清晰；不做 RPC 风格（`/api/doComplete`） |
| 编码 | 全链路 UTF-8 | |

### 认证

```
Authorization: Bearer <JWT>
```

- JWT **HS256**，载荷只放 `userId`（不放 openid、不放手机号、不放角色）。
- 有效期 **7 天**，**无 refresh token**（过期就重新 `wx.login`，微信端静默、无感）。
- 由 **Spring Security** 的 `OncePerRequestFilter` 校验，认证结果进 `SecurityContextHolder`。
- 无状态：`SessionCreationPolicy.STATELESS`。

### 响应体

```json
{ "code": 0, "message": "ok", "data": { } }
```

- `code = 0` 成功；非 0 时 **HTTP status = `code / 100`（整除）**。
  `40901 → HTTP 409`、`50301 → HTTP 503`。
- `message` 面向开发者，不做 i18n，**不用于面向用户的文案**。

### 时间

- 传输格式：**ISO-8601 字符串**，例 `2026-11-14T21:00:00`。
- 业务日期：`YYYY-MM-DD`。
- 服务端时区固定 `Asia/Shanghai`；**小程序端也按这个时区显示日期**，不跟设备时区走。
- 服务端内部统一用 `java.time` + 注入的 `Clock`。

### 分页

```
GET /api/v1/events?page=1&size=20
→ data: { list: [...], total: 123, page: 1, size: 20 }
```

`page` 从 1 开始，`size` 默认 20、上限 100。

### 幂等

- 「确认授权」等"加分"操作，用**带条件的原子更新**（`WHERE confirmed_at IS NULL`）保证只生效一次。
- 「打卡」用 `completion.uk_goal`（一条目标只能打卡一次）保证。
- 「21:00 扫描」用 `event.uk_goal_type_receiver` 保证（每个收件人一条）。

### 微信侧协议

| 能力 | 用途 | 关键约束 |
|---|---|---|
| `wx.login` → `code2Session` | 换取 openid / session_key | `code` 5 分钟有效、一次性；`session_key` 存 Redis 带 TTL |
| `wx.requestSubscribeMessage` | 取得一次性订阅授权 | **只能在用户点击回调里调用**；一次最多 5 个模板 id；**只用 1 个** |
| 订阅消息下发 | 把事件推给监督者 | `thing` ≤ 20 字；打卡心得**不进模板**；`page` 路径须与 `app.json` 一致 |
| `subscribe_msg_sent_event` | 事后对账（额度 vs 微信侧） | **MVP 不实现**，但服务端预留接收入口 |

---

## 3. 错误码

集中定义在 `ErrorCode` 枚举，**禁止散落数字**。

| 段 | 含义 | HTTP | 示例 |
|---|---|---|---|
| `400xx` | 参数/格式错误 | 400 | `40001` 参数缺失、`40002` 参数超长（目标标题 > 20 字）、`40003` 参数不合法（类型不匹配/取值越界） |
| `401xx` | 未认证 | 401 | `40101` token 无效或过期 |
| `403xx` | 无权限 | 403 | `40301` 不是这条关系的成员 |
| `404xx` | 资源不存在 | 404 | `40401` 关系不存在、`40402` 目标不存在、`40403` 事件不存在、`40406` 清单项不存在 |
| `409xx` | 状态冲突 | 409 | `40901` 该目标已打卡、`40902` 邀请码已被使用、`40903` 关系已解散 |
| `422xx` | 业务规则不允许 | 422 | `42201` 打卡必须带下一个目标、`42202` 目标标题不能为空、`42211` 目标还没到期（不能提前打卡/勾选） |
| `429xx` | 触发限流 | 429 | `42901` 操作过于频繁 |
| `500xx` | 内部错误 | 500 | `50000` 未分类异常 |
| `503xx` | 外部依赖失败 | 503 | `50301` 微信接口调用失败、`50302` 额度扣减失败、`50303` 头像存储服务不可用 |

约定：
- `message` 给开发者看，可以带上下文（例："目标 {id} 已完成，不能重复打卡"）。
- 面向用户的文案由小程序端维护，**后端不下发用户文案**。
- 新增错误码从所属段的末尾往后排，**不复用已废弃的号**。

---

## 4. 选型结论与理由

记录**拒绝掉的选项**，避免半年后有人再提一遍。

| 决策 | 选了 | 没选 | 为什么 |
|---|---|---|---|
| 数据库 | MySQL 8.0 | PostgreSQL | 原文档 DDL 已是 MySQL 语法（`ON DUPLICATE KEY UPDATE`、内联 `KEY`），换 PG 等于重写 |
| ORM | MyBatis-Plus | JPA / Hibernate | 需要写带条件的原子更新（`WHERE remaining_count > 0`）和 `ON DUPLICATE KEY`，JPA 在这儿是负担 |
| 迁移 | Flyway | 手工执行 SQL | 后面必然要改表（打卡日历、评价），需要可追溯的版本化迁移 |
| 外键 | **保留，但禁止 `ON DELETE CASCADE`** | 全部去掉（阿里手册做法） | 这个库的历史数据只增不改：删父行时该**报错拦住**，而不是静默把子行一起删掉。不带级联的外键仍然挡「插入孤儿数据」（1452）和「删父行留垃圾」（1451）—— 两条都实测过 |
| 认证 | Spring Security + 自定义 JWT 过滤器 | 自建 `HandlerInterceptor` + `ThreadLocal` | 标准机制可组合、可测试、可审计；红线里已禁止自建拦截器 |
| 网关 | 无 | Spring Cloud Gateway | 单体应用加网关是纯粹的复杂度；拦截器 + Security 过滤器链足够 |
| 模块拆分 | 单 Maven 模块 | 多模块 / 微服务 | MVP 阶段，微服务只会让事务边界和部署复杂十倍 |
| 前端 | 原生小程序 | uni-app / Taro | 不需要跨端，也不需要构建步骤；原生零依赖最省心 |
| 缓存 | Redis | 内存 Map | 多实例部署时内存缓存不一致；且 `session_key` 需要跨请求存活 |
| 异步 | 提交后同步尝试推送 | `@Async` + 重试队列 + outbox | 规格已定"错过就错过"，做重试队列是给自己加需求 |
| 分布式锁 | 不用 | Redis 分布式锁 | 额度扣减已由 SQL 原子更新保证，加锁只会引入新的不一致 |

---

## 5. 待定

- **部署形态**：传统云服务器（自装 MySQL/Redis + jar + Nginx + HTTPS 证书）
  vs 小程序云托管。影响：是否要写 Dockerfile、是否要云数据库。
  **开工前必须定。**
- **域名与备案**：小程序要求 request 域名已备案 + HTTPS 证书。
- **微信订阅消息模板 id**：需在小程序后台申请，**代码里用配置占位，真实值走环境变量**。

## 6. 依赖管理

- 运行时依赖**必须**先登记进本文档 §1，再进 `pom.xml`。
- 版本由 `dependencyManagement` 统一；**禁止**在单个依赖上写版本号。
- 升级依赖单独开任务，不与业务改动混在一起。
