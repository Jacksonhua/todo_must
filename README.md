# 双人 Todo

微信小程序。两个人互相盯着对方完成每天的目标 —— 你给我承诺，我盯着你。

## 仓库结构

```
todo/
├── AGENTS.md                # 代码红线（行级，违反即拒绝合并）
├── GLOSSARY.md              # 领域术语表（改代码前先读）
├── docs/
│   ├── SPEC.md              # 产品与流程规格：核心闭环、事件规则、额度规则、微信模板
│   ├── API.md               # API 清单 + 约束
│   ├── tasks.md             # 任务清单（20 个任务，一个任务 = 一个分支 = 一个提交）
│   ├── tech-stack.md        # 技术约束：技术栈、协议选型、错误码体系
│   ├── workflow.md          # 开发流程：任务粒度、分支策略、提交规范、TDD
│   └── adr/                 # 5 条关键决策记录
└── backend/
    └── src/main/resources/db/migration/V1__init.sql   # MySQL 8.0 初始结构（Flyway）
```

前端（`miniprogram/`）尚未创建 —— 页面清单见 `docs/SPEC.md` 与本文件末尾。

## 一句话说清它怎么运作

> 你定下一个目标并打卡，同时接上明天的目标；TA 收到通知、评论并确认（= 授权 TA 下次提醒你）；
> 当天 21:00 你还没完成，TA 会收到"你还没做"。

细节全在 `docs/SPEC.md`，术语在 `GLOSSARY.md`，为什么这么设计在 `docs/adr/`。

## 技术栈

- 后端：Java 17 + Spring Boot 3.3.x + MyBatis-Plus + WxJava + MySQL 8.0 + Redis + Flyway
- 前端：原生微信小程序（无框架、无构建步骤）
- 时区：`Asia/Shanghai`（服务端与小程序端统一）
- 详见 `docs/tech-stack.md`

## 代码红线（摘要）

构造器注入 · 统一 `{code, message, data}` 响应 · `BusinessException` + 分段错误码 ·
`BCryptPasswordEncoder` · 凭据不入库、`session_key` 只进 Redis ·
Spring Security 标准机制（不造拦截器）· 配置化禁魔法值、状态用 enum ·
先写测试再写实现（JaCoCo 门禁 70% / service 包 85%）· 事务只在 Service ·
扣减类操作用带条件的原子 SQL · 注入 `Clock` 不用 `new Date()`。

**完整清单见 `AGENTS.md`（含合并前自检表）。**

## 本地开发环境（本机现状）

| 组件 | 状态 |
|---|---|
| JDK 17 | ✅ `C:\Program Files\Java\jdk-17`（`JAVA_HOME` 当前仍指向 JDK 8，**构建前要改**） |
| JDK 21 | ❌ 未装（Spring Boot 3 用 17 也行） |
| Maven 3.9.9 | ✅ 已下载到 `%TEMP%\opencode\tools\apache-maven-3.9.9` |
| MySQL 8 | 待装 |
| Redis | 待装 |

> ⚠️ 本机的全局 git 代理 `127.0.0.1:34210` 当前**没有进程监听**，会导致所有 git clone 失败
> （包括 `mvn` 拉取依赖时如果走 git 协议）。需要时先启动代理客户端，或
> `git config --global --unset http.proxy https.proxy`。

## 当前进度

- ✅ 领域模型、术语表、5 条 ADR、流程规格、API 清单、MySQL schema
- ✅ `AGENTS.md` 行级红线、`tech-stack.md` 技术约束、`workflow.md` 开发流程、`tasks.md` 任务清单
- ✅ **T-001 构建骨架与公共设施** —— `mvn -q verify` 通过，30 个测试，指令覆盖率 88.6%
- ✅ **T-002 登录与 JWT** —— 累计 52 个测试，service/security/controller 包行覆盖率 100%
- ✅ **T-003 邀请码生成与查询** —— 累计 68 个测试
- ✅ **T-004 接受邀请（建关系 + 初始目标 + 额度 +1）** —— 累计 78 个测试
- ✅ **T-005 我的关系列表** —— 累计 86 个测试
- ✅ **T-006 关系解散** —— 累计 94 个测试
- ✅ **T-007 当前目标查询与补建** —— 累计 108 个测试
- ✅ **T-008 打卡（完成 + 接续下一条目标）** —— 累计 128 个测试
- ✅ **T-009 额度扣减与微信推送** —— 累计 140 个测试 · **核心闭环已通**
- ✅ **T-010 改期** —— 累计 150 个测试
- ✅ **T-011 21:00 定时任务** —— 累计 154 个测试
- ✅ **T-012 收件箱与事件详情** —— 累计 168 个测试
- ✅ **T-013 评论与确认** —— 累计 175 个测试
- ⬜ T-014 ~ T-020
- ⬜ `miniprogram/` 源码（9 个页面）
- ⬜ 微信订阅消息模板申请（后台申请模板 id）

**本地构建**（JDK 17 + Maven 3.9）：

```bash
cd backend
mvn -q verify                    # 构建 + 测试 + 覆盖率门禁
mvn -q verify -Pintegration      # 集成测试（需要 Docker）
```

## 核心设计（速查）

| | |
|---|---|
| 关系 | **有向**的 `(被监督者, 监督者)`，联合主键。一条关系 = 一条目标链 = 一份额度 |
| 目标链 | 每人每关系一条，打卡 = 完成当前 + 提交下一条（强制，链不可断） |
| 事件 | 完成 / 未完成 / 改期 —— 同一种东西，同一张表 |
| 额度 | 尝试推送时扣，失败不回补（宁可少推，不可多算） |
| 通知 | 只从被监督者流向监督者；被监督者只看站内 |
| 漏打卡 | 链条停住 + 首页显式提示"对方已 N 天未打卡"，不自动顺延 |

## 小程序页面（9 个）

1. 登录/授权 · 2. 首页 · 3. 邀请生成页 · 4. 接受邀请页 · 5. **打卡页** · 6. 改期页 ·
7. 事件详情页 · 8. 收件箱 · 9. 关系详情页（时间线）

TabBar：**首页 / 收件箱 / 我的**

## 后续方向（当前结构不挡路）

- 打卡日历
- 监督评价（在评论旁挂评分）
- 评论可回复（`comment` 加 `parent_id`）
- `subscribe_msg_sent_event` 对账（额度与微信侧校准）
