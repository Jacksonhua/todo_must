# 开发流程

> 配套：`AGENTS.md`（行级红线）、`docs/tech-stack.md`（技术约束）。

## 1. 核心原则

> **一个任务 = 一个分支 = 一个提交。**

`main` 的历史是线性的，每个提交对应一个**可独立验收、可独立回滚**的任务。
这让 `git bisect` 和 `git revert` 永远有意义，也让"这个改动为什么在"能被追溯到任务单。

---

## 2. 任务粒度

### 什么算一个任务

一个任务是**一个可独立验收的变更**。以下任一条成立时**必须拆开**：

- 跨越两个以上领域模块（`relation` / `goal` / `event` / `notify` / `auth`）
- 同时改了行为**和**改了表结构
- 包含可以独立上线的新能力
- 改动量超过约 300 行
- 需要不同的人来验

### 不算任务的事

- 修格式、加注释、改 typo → 直接进当前任务
- 升级依赖 → **单独开任务**，不与业务改动混在一起
- 纯重构 → 单独开任务，且**不改行为**（有测试兜底）

### 任务单模板

```markdown
## T-<编号> <一句话标题>

**背景**
为什么需要这个改动。（业务语言，不写代码细节）

**验收标准**
- Given <前置状态>，When <操作>，Then <可观察的结果>
- ...

**影响范围**
- 表：<是否涉及 schema 变更，是则写明新表/新列>
- 接口：<新增/变更的 endpoint>
- 文档：<需要同步的 GLOSSARY / SPEC / API / ADR>

**测试要求**
- 单元测试：<测什么>
- 集成测试：<测什么>（涉及 SQL/事务时必填）
- 接口测试：<测什么>（涉及鉴权时必填）
```

---

## 3. 分支策略

**不搞 `develop` / `release` / `feature/*` 长期分支。** 团队小、变更密，
长期分支只会制造合并地狱。

```
main                              # 始终可构建、可部署
 └─ task/T-<编号>-<简述>           # 从 main 切出，生命周期 = 一个任务
```

规则：

| 项 | 规则 |
|---|---|
| 切分支 | 从 **最新的 `main`** 切出，命名 `task/T-<编号>-<简述>` |
| 分支存活 | ≤ 3 天。超了说明任务拆得太大，回去拆 |
| 推送 | 禁止直接 push 到 `main` |
| 合并 | **squash merge** → `main` 上落**一个**提交 |
| 合并后 | **立刻删除**分支 |
| 紧急修复 | 从 `main` 切 `fix/T-<编号>-<简述>`，走同样的流程 |

**本地提交可以多次**（Red/Green/Refactor 分开提交，便于回看演进），
**合并时 squash 成一个**。

---

## 4. 提交规范

**Conventional Commits**：

```
<type>(<scope>): <subject>
```

| type | 用于 |
|---|---|
| `feat` | 新功能 |
| `fix` | 修 bug |
| `refactor` | 不改行为的重构 |
| `test` | 只动测试 |
| `docs` | 只动文档 |
| `chore` | 构建/依赖/杂项 |
| `build` | 构建系统 |
| `perf` | 性能 |

| scope | 模块 |
|---|---|
| `auth` | 登录、JWT、Spring Security |
| `relation` | 关系、邀请码 |
| `goal` | 目标链、打卡、改期 |
| `event` | 事件、评论、确认、收件箱 |
| `notify` | 微信推送、额度 |
| `infra` | 配置、异常、响应体、公共设施 |
| `db` | schema 迁移 |

- `subject`：**中文**，动词开头，不超过 50 字，不以句号结尾。
- `body`（可选）：说明**为什么**，尤其是"为什么不用另一种做法"。
- `footer`（可选）：`Refs: T-<编号>`。

示例：

```
feat(goal): 打卡时强制提交下一个目标

链不可断是产品成立的前提，否则 21:00 的到期检查会悬空。
下一条的到期日由服务端算，避免客户端决定日期。

Refs: T-012
```

---

## 5. 合并前检查

每个任务合并前逐条过（就是 `AGENTS.md` 末尾那份清单）：

- [ ] `mvn -q verify` 通过（含 JaCoCo 覆盖率门禁）
- [ ] 测试全绿；新代码有测试
- [ ] 无红线违反（对照 `AGENTS.md`）
- [ ] **有 schema 变更 → 新增 Flyway 迁移文件**（`V<n>__xxx.sql`），**没改旧文件**
- [ ] 没有调试代码；没有裸的 `// TODO`
- [ ] 领域命名与 `GLOSSARY.md` 一致
- [ ] 相关文档已同步（`GLOSSARY.md` / `docs/SPEC.md` / `docs/API.md` / `docs/adr/`）
- [ ] 错误码若新增，已登记进 `ErrorCode` 枚举与 `docs/tech-stack.md` §3

---

## 6. TDD 工作流

每个任务按 **Red → Green → Refactor** 走：

```
1. Red      先写失败测试。确认它确实失败（失败原因正确，不是编译不过）
2. Green    写最小实现让测试通过。不许顺手写"以后可能用得上"的代码
3. Refactor 在测试保护下整理实现。重构期间测试必须一直是绿的
4. 验证    mvn -q verify
5. 提交    本地可以多次提交，合并时 squash 成一个
```

### 测什么

| 改动类型 | 必测 |
|---|---|
| 业务规则 | 单元测试：规则的**边界**（临界值、重复调用、空值） |
| 自定义 SQL | SQL 测试（H2，默认 `mvn verify`）：语法、列名、结果映射 |
| 唯一键 / 原子扣减 / 并发 | 集成测试（真 MySQL，`-Pintegration`） |
| 接口 | 接口测试（MockMvc + Security）：路由、鉴权、响应体形状 |
| 外部调用 | mock 掉微信，断言**调用次数**和**参数** |
| 定时任务 | 集成测试：跑两次不产生重复事件（幂等） |

### 绝不允许的测试

- 依赖真实的当前时间 → 用注入的 `Clock` 固定
- 依赖真实网络 / 真实微信接口 → mock
- 默认测试依赖开发者本地的 MySQL / Redis → 日常用 H2；只有 `-Pintegration` 才碰真库
- 只断言"没抛异常"而不断言结果
- 测试之间有顺序依赖

---

## 7. 本地命令

```bash
# 构建 + 测试 + 覆盖率门禁（提交前必跑）
mvn -q verify

# 只跑单元测试（快）
mvn -q test

# 只跑集成测试（真 MySQL，库 duotodo_test，需要先建库授权）
mvn -q verify -Pintegration

# 看覆盖率报告
open target/site/jacoco/index.html
```

前端小程序无构建步骤，用微信开发者工具打开 `miniprogram/` 目录即可。

```bash
# 前端测试（零依赖，Node 自带 assert）
node miniprogram/test/index.js
```

---

## 8. 缺陷处理

| 场景 | 做法 |
|---|---|
| 线上 bug | 从 `main` 切 `fix/T-<编号>-<简述>`，**先写复现测试**，再修 |
| 需求变更 | 先改文档（`SPEC.md` / `GLOSSARY.md`），再改代码 —— **文档先行** |
| 发现设计错误 | **开 ADR**，把旧决策标为 `superseded by ADR-NNNN`，不偷偷改历史 |

---

## 9. 开工前的准备清单

- [ ] `git init` + 首次提交（把现有文档作为根提交）
- [ ] `.gitignore`：`.idea/`、`target/`、`*.log`、`.env`、`node_modules/`、`dist/`
- [ ] 把 `backend/src/main/resources/db/schema.sql` **原样移动**到
      `backend/src/main/resources/db/migration/V1__init.sql`（启用 Flyway）
- [ ] `JAVA_HOME` 指向 JDK 17（当前指向 JDK 8）
- [ ] 装 MySQL 8 + Redis（或用 Docker）
- [ ] 定部署形态（`docs/tech-stack.md` §5 待定项）
