# 剩下的事

> 生成于代码全部完成之后。勾选框用 `- [ ]`。
> 每条都写了**为什么**和**怎么验** —— 不写"完成度"，写可执行的验收动作。
>
> 相关文档：技术约束 `tech-stack.md` · 开发流程 `workflow.md` · 任务清单 `tasks.md` · 视觉规范 `UI.md`

**图例**：🔴 阻断上线 · 🟡 上线前该做 · 🟢 上线后做 · ⚙️ 技术债

---

## 🔴 P0 · 阻断上线

### 环境

- [ ] ~~**装 MySQL 8 + Redis**~~ ✅ **已满足** —— 本机 `MySQL80`（8.0.37，3306）和
      `Redis`（5.0.14，6379，免密）都在跑。剩下的只是**账号密码**
      → 见 `local-dev.md` §1 建库建号
      *怎么验*：`mvn spring-boot:run` 能起来，`/actuator/health` 返回 `UP`，且 Flyway 建出 7 张表

- [ ] **重置 MySQL root 密码**（用户忘了）—— 两条路：
      ① MySQL Installer → Reconfigure → Advanced Configuration → Accounts and Roles → 重设密码
      ② 管理员 PowerShell 跑 `%TEMP%\opencode\reset-mysql-root.ps1`（改完密码 `Duotodo#2026`）
      ⚠️ 脚本第 5 步会去掉 `skip-grant-tables` —— **务必确认它被去掉了**，否则 MySQL 一直免密

- [ ] **建库建号** —— `CREATE DATABASE duotodo / duotodo_test` + `duotodo` 用户，
      SQL 见 `local-dev.md` §1。表结构不用手建，Flyway 会自动跑 ✓

- [ ] **装 Docker**（为了跑 Testcontainers 集成测试）—— 没有它 `mvn verify -Pintegration` 跑不了
      *怎么验*：`mvn -q verify -Pintegration` 全绿
      💡 **备选**：既然本机有真 MySQL，集成测试也可以直接打本机 `duotodo_test` 库（CI 上再挂 MySQL service），
      这样不用 Docker 也能验 —— 见 P1「集成测试」

- [ ] **申请微信订阅消息模板** —— 小程序后台申请一次性订阅模板，拿到 **模板 id** 和**字段名**
      *怎么验*：模板的字段名和 `app.wechat.subscribe.field-name/field-goal/field-time/field-status` 完全一致；`thing` 类字段 ≤ 20 字
      ⚠️ 这里最容易翻车 —— 字段名对不上就是 `47003`，推送**静默全废**

- [ ] **配置小程序 AppID / Secret** —— `WX_APPID`、`WX_SECRET`；前端 `miniprogram/config.js` 里的 `SUBSCRIBE_TEMPLATE_ID` 和后端**必须一致**

- [ ] **生成 JWT 密钥**（≥ 32 字节）→ 环境变量 `JWT_SECRET`
      *怎么验*：不给或给短了，**应用启动即失败**（这是故意的，不是 bug）

- [ ] **改 `miniprogram/config.js` 的 `BASE_URL`** —— 现在指向 `http://127.0.0.1:8080`，上线要换成正式域名（**必须 HTTPS**）

### 真实链路验证（最重要：整条链路一次都没在真机上跑过）

- [ ] **登录链路** —— `wx.login` → `code2Session` → 签发 JWT → 落到 storage
      *怎么验*：真机进小程序，能拿到 token，`GET /auth/me` 返回自己的昵称

- [ ] **两个人建关系** —— A 生成邀请码 → 分享给 B → B 接受（**授权弹窗真的弹出来了**）→ 关系建立、额度 +1
      *怎么验*：A 的首页出现 B，B 的首页出现 A

- [ ] **打卡 → 推送** —— A 打卡 → **B 的微信真的收到订阅消息** → B 评论并确认 → B 的额度 +1
      *怎么验*：微信里收到消息，落地页能跳到事件详情

- [ ] **21:00 催促** —— 改系统时间或手动调一次 `GoalExpiryScheduler`，验证「未完成」事件能推到对方
      *怎么验*：对方微信收到"还没完成"

- [ ] **模板字段不越界** —— 用一个 20 字昵称 + 20 字目标名跑一次推送，确认**不报 `47003`**

### 部署

- [ ] **定部署形态** —— 传统云服务器（自装 MySQL/Redis + jar + Nginx + 证书）还是小程序云托管？
      Dockerfile 已写好（多阶段、非 root、时区固定 Asia/Shanghai），但**要不要用它**还没定
      *怎么验*：能访问 `https://<域名>/actuator/health`

- [ ] **域名备案 + HTTPS 证书**（小程序强制）

- [ ] **小程序后台配 request 合法域名** —— 必须和 `BASE_URL` 一致

- [ ] **数据库备份策略** —— 打卡记录是用户的情感数据，丢了就没了

---

## 🟡 P1 · 上线前该做

### 集成测试（现在最大的代码缺口）

> 下面三条**只在 mock 层测过**，没有真 MySQL 验证过。并发相关的 bug 恰恰是 mock 测不出来的。

- [ ] **T-022 并发接受同一邀请码只有一个成功** —— 靠 `relation` 联合主键 + `invitation.used_by IS NULL` 条件更新兜底
      *怎么验*：集成测试里 10 个线程同时接受同一个 code，断言只建出 1 条 relation

- [ ] **T-023 并发扣减额度不为负** —— 靠 `WHERE remaining_count > 0` 兜底
      *怎么验*：10 个线程同时对只有 1 次额度的关系发推送，断言 `remaining_count` 是 0 不是 -1

- [ ] **T-024 定时任务跑两次不产生重复事件** —— 靠 `event.uk_goal_type` 兜底
      *怎么验*：连续跑两次 `markMissedGoals()`，断言 `event` 表只有 1 行

- [ ] **T-025 唯一约束真的生效** —— `completion.uk_goal`（一条目标只能打卡一次）、`invitation` 主键
      *怎么验*：集成测试里重复插同一个 goal 的 completion，断言抛 `DuplicateKeyException`

### CI

- [ ] **GitHub Actions** —— 后端 `mvn -q verify` + 前端 `node miniprogram/test/index.js`，两个都必须过
      *怎么验*：推一个故意写坏的提交，CI 红

- [ ] **JaCoCo 覆盖率门禁接进 CI**（pom 里已经配了，别只在本地生效）

### 文档

- [ ] **本地起服务的 README** —— 环境变量清单、Flyway 怎么跑、怎么用两个微信号实测
- [ ] **部署文档** —— 定了形态之后写
- [ ] **小程序审核注意事项** —— 类目选择（个人主体能不能用订阅消息？需不需要资质）

### 运维

- [ ] **日志收集** —— 现在只有 stdout
- [ ] **关键指标告警** —— 21:00 定时任务有没有跑、推送失败率、额度耗尽的关系数
- [ ] **数据清理** —— 过期的邀请码（7 天）、长期未读的站内通知

---

## 🟢 P2 · 上线后做（已知的功能缺口）

> 这几个是你明确说"后面还会再加"的，以及设计里留了口子但没做的。

- [ ] **打卡日历** —— 数据已经够了（`goal.due_date` + `completion`），按天聚合即可
- [ ] **监督评价** —— 把「评论」升级成「评论 + 评分」。当前 `comment.content` 是自由文本，
      加个 `score` 字段就行，**事件 / 额度 / 推送模型都不用动**
- [ ] **评论可回复** —— `comment` 加 `parent_id`，现有行 parent_id 为 NULL
- [ ] **分享给微信好友列表** —— `wx.getFriendCloudList`，需要小程序审核
- [ ] **微信头像昵称填写能力** —— 现在昵称是登录页手填的，没走
      `button open-type="chooseAvatar"` + `input type="nickname"` 那套
- [ ] **多个监督者时的额度提示** —— 一个人被 3 个人监督时，额度分散在 3 条关系里，
      首页目前是分关系显示的
- [ ] **订阅消息的多个模板** —— 现在完成/未完成共用一个模板（靠 `thing4` 区分状态）；
      如果微信后台的模板审核不通过这个组合，就得拆成两个模板 → 那时额度池也要拆

---

## ⚙️ 技术债

- [ ] **`subscribe_msg_sent_event` 对账** —— 微信不提供"查询剩余订阅次数"的接口，
      只能靠服务端事件推送事后校准。现在是"宁可少推不可多算"的保守策略，
      长期可能与微信侧漂移
- [ ] **`X-Forwarded-For` 的可信度** —— 限流取客户端 IP 优先读这个头，
      **前提是反向代理必须覆写它**（客户端可以伪造）。部署时要确认代理配置
- [ ] **`docs/tasks.md` 的状态同步** —— 任务清单是仓库内载体，没接 issue tracker
- [ ] **`global-config` 的 MyBatis-Plus 严格模式** —— 没开 `checkConfigLocation` 之类的严格校验
- [ ] **Spring Security 的白名单集中度** —— 目前白名单在 `SecurityConfig` 的常量数组里，
      以后接口多了可能要挪到配置
- [ ] **`GET /api/v1/auth/me` 的头像** —— 头像 URL 存的是微信侧链接，
      会不会过期没验证过

---

## 一句话总结

**代码写完了，但一行都没在真机上跑过。**
P0 里"真实链路验证"那 5 条是最该先做的 —— 它们能一次性暴露模板字段名、
登录链路、推送落地页这一类**只有真机能暴露**的问题。
