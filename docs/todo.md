# 剩下的事

> 生成于代码全部完成之后。勾选框用 `- [ ]`。
> 每条都写了**为什么**和**怎么验** —— 不写"完成度"，写可执行的验收动作。
>
> 相关文档：技术约束 `tech-stack.md` · 开发流程 `workflow.md` · 任务清单 `tasks.md` · 视觉规范 `UI.md`

**图例**：🔴 阻断上线 · 🟡 上线前该做 · 🟢 上线后做 · ⚙️ 技术债

---

## 🔴 P0 · 阻断上线

### 环境

- [x] **JDBC URL 的 `characterEncoding` 写错了** ✅ 已修
      —— 之前写的是 `characterEncoding=utf8mb4`（MySQL 的字符集名），
      但 JDBC 这个参数要的是 **Java 字符集名**（`UTF-8`），
      结果应用启动直接报 `Unsupported character encoding 'utf8mb4'`。
      **这个 bug 只有真跑一次才会暴露** —— 单元测试和接口测试都碰不到数据源。
      `application.yml` 和 `application-integration.yml` 都已改成 `UTF-8` ✓

- [x] ~~**装 MySQL 8 + Redis**~~ ✅ **已满足** —— 本机 `MySQL80`（8.0.37，3306）和
      `Redis`（5.0.14，6379，免密）都在跑。`duotodo` 账号可用（密码在密码管理器里），
      `duotodo` 库已建好 ✓
      *怎么验*：`mvn spring-boot:run` 能起来，`/actuator/health` 返回 `UP`，且 Flyway 建出 7 张表

- [x] ~~**重置 MySQL root 密码**~~ ⏭️ **不需要了** —— `duotodo` 账号够用
      （`GRANT ALL ON duotodo.*`，含该库的 CREATE）。只有**建测试库**还需要 root

- [ ] **建测试库** —— 集成测试要用独立的库，别污染开发库：
      ```sql
      CREATE DATABASE duotodo_test DEFAULT CHARACTER SET utf8mb4;
      GRANT ALL ON duotodo_test.* TO 'duotodo'@'%';
      ```
      需要 root 一次。或者把测试库指向 `duotodo`（`DB_NAME_TEST=duotodo`），
      代价是测试会清空开发库
      *怎么验*：`mvn -q verify -Pintegration` 全绿

- [x] **装 Docker** —— **不再必需** ✅ 集成测试已改为打**真 MySQL**
      （开发机没 Docker，而并发正确性恰恰是 mock 测不出来的部分）。
      CI 上挂个 MySQL service 即可

- [x] **申请微信订阅消息模板** ✅ —— 已申请到「服务状态提醒」（模板编号 28581，办公类）
      *怎么验*：字段名 `thing1` 服务名称 / `thing2` 客户名称 / `phrase3` 当前状态 / `thing4` 备注，
      与 `app.wechat.templates.daily` 完全一致；`thing` 类字段 ≤ 20 字、`phrase` ≤ 5 个汉字
      ⚠️ 这里最容易翻车 —— 字段名对不上就是 `47003`，推送**静默全废**
      只有一个模板，日常提醒与断卡共用（ADR-0010）

- [x] **配置小程序 AppID / Secret** ✅ —— `wx91271f406653953a` + 已验通的 AppSecret
      （用 `/cgi-bin/token` 确认过）。本机真实值放在 **`backend/application-local.yml`**，
      这个文件被 `.gitignore` 排除，且**不在** `src/main/resources/` 里（否则会被打进 jar）；
      `application.yml` 里只留 `${WX_SECRET:}` 空默认值
      ⚠️ 历史遗留：`8dc3836` 那次提交把 AppSecret / DB 口令 / JWT 密钥**写进了 application.yml**。
      仓库没有 remote、从没推出去过，所以没有外泄面；但如果以后要开源或推到 GitHub，
      **先重置 AppSecret**（微信公众平台 → 开发管理 → 开发设置 → 重置），别指望删掉 commit 就行
- [x] **前端 `config.js` 的 `SUBSCRIBE_TEMPLATE_ID` 与后端一致** ✅ —— 都是
      `OLErjQ3NN9BBoUgEOBkk1867zwZmP-ncE64Akhex924`；留空则前端跳过授权弹窗

- [x] **生成 JWT 密钥**（≥ 32 字节）→ `application-local.yml` 或环境变量 `JWT_SECRET`
      *怎么验*：不给或给短了，**应用启动即失败**（这是故意的，不是 bug）

- [x] **改 `miniprogram/config.js` 的 `BASE_URL`** ✅ —— 已切到 `https://wx.whhlovexmy.cn`（版本 1.8.0）
      ⚠️ 这个域名当前 **80/443 都连不上**（DNS 已解析到 106.55.57.159）——
      服务器 / 安全组 / 证书没就位之前，体验版打开就是「网络不太通」

### 真实链路验证（最重要：整条链路一次都没在真机上跑过）

> **前置**：先让第二个人能打开小程序，否则下面全部做不了 ——
> 见 [`docs/local-dev.md`](./local-dev.md) §5「让别人也能打开（体验版）」。
> 开发版 / 真机调试的分享卡片**别人点开一定无效**，必须走体验版 + 体验成员白名单。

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
      两种构建方式：`Dockerfile`（容器内 Maven，可复现）与 `Dockerfile.prebuilt`（本机先 `mvn package`，镜像几秒）
      *怎么验*：能访问 `https://<域名>/actuator/health`

- [ ] **域名备案 + HTTPS 证书**（小程序强制）

- [ ] **小程序后台配 request 合法域名** —— 必须和 `BASE_URL` 一致

- [ ] **数据库备份策略** —— 打卡记录是用户的情感数据，丢了就没了

---

## 🟡 P1 · 上线前该做

### 集成测试（现在最大的代码缺口）

> 下面几条**只在 mock 层测过**，没有真 MySQL 验证过。并发相关的 bug 恰恰是 mock 测不出来的。
>
> ✅ **已改为打真 MySQL**（不再依赖 Docker）：`src/test/resources/application-integration.yml`
> + `ConcurrencyIntegrationTest`。跑法 `mvn -q verify -Pintegration`，需要 `duotodo_test` 库。

- [ ] **T-022 并发接受同一邀请码只有一个成功** —— 靠 `relation` 联合主键 + `invitation.used_by IS NULL` 条件更新兜底
      *怎么验*：集成测试里 10 个线程同时接受同一个 code，断言只建出 1 条 relation
      *状态*：测试已写好，**等测试库就绪后跑**

- [ ] **T-023 并发扣减额度不为负** —— 靠 `user_push_quota` 上的 `WHERE remaining_count > 0` 兜底
      *怎么验*：10 个线程同时对只有 1 次额度的关系发推送，断言 `remaining_count` 是 0 不是 -1
      *状态*：测试已写好，**等测试库就绪后跑**

- [ ] **T-024 定时任务跑两次不产生重复事件** —— 靠 `event.uk_goal_type_receiver` 兜底
      *怎么验*：连续跑两次 `markMissedGoals()`，断言 `event` 表只有 1 行
      *状态*：测试已写好，**等测试库就绪后跑**

- [ ] **T-025 唯一约束真的生效** —— `completion.uk_goal`（一条目标只能打卡一次）、`invitation` 主键
      *怎么验*：集成测试里重复插同一个 goal 的 completion，断言抛 `DuplicateKeyException`
      *状态*：测试已写好，**等测试库就绪后跑**

### CI

- [x] **GitHub Actions** —— 后端 `mvn -q verify` + 前端 `node miniprogram/test/index.js`，两个都必须过
      *怎么验*：推一个故意写坏的提交，CI 红
      已加 `.github/workflows/ci.yml`；默认用 H2，不挂 MySQL/Redis

- [x] **JaCoCo 覆盖率门禁接进 CI**（pom 里已经配了，别只在本地生效）
      —— `mvn verify` 里的 `jacoco:check` 就是门禁，CI 直接跑它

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
- [x] ~~**微信头像昵称填写能力**~~ ✅ **T-026 已做** —— 「我的」页用
      `button open-type="chooseAvatar"` + `input type="nickname"`（微信会预填昵称，用户不用打字）
- [ ] **TabBar 没有图标** —— 现在是纯文字的 3 个 tab（首页 / 收件箱 / 我的）。
      整个仓库**刻意不放二进制资源**（头像都用渐变首字母兜底），所以图标要么走
      `"custom": true` + 自绘 `custom-tab-bar` 组件（用 CSS/字符画），要么破例放 PNG。
      不做的话不算 bug，但视觉上确实朴素
- [ ] **多个监督者时的额度提示** —— 一个人被 3 个人监督时，额度分散在 3 条关系里，
      首页目前是分关系显示的
- [ ] **订阅消息的多个模板** —— 现在完成/未完成共用一个模板（靠 `thing4` 区分状态）；
      如果微信后台的模板审核不通过这个组合，就得拆成两个模板 → 那时额度池也要拆

---

## ⚙️ 技术债

### 前端测试缺口（部分已覆盖，下面是还没自动化的）

> 已由 T-041 / T-045 / T-050 和留言实时化补上的：卡片点击进详情、勾选单向与失败回滚、
> 目标页留言键盘、收件箱待办角标、补打卡/结案文案。
>
> **下面这些仍然没有自动化**，改动相关页面时必须手动点一遍：
>
> - 首页卡片：`currentGoal` 有清单时显示 `2/5`；链断了显示 `0/0` 而不是 `2/0`
> - 详情页：监督者看到的是只读清单，**没有勾选框**
> - 详情页：明天那份（`canTickItems=false`）不渲染勾选框
> - 详情页：编辑清单（加项 / 删项 / 改文字 / 切换三个标记）后整体提交
> - 邀请页：可以不填清单直接生成邀请码
> - 邀请页：填 6 项时前端就拦住（不要等后端 40002）
> - 留言：写完立刻出现在流里，对方看到未读数 +1
> - 留言：打开详情页后未读数清零
> - 打卡页：心得落成一条留言，详情页能看到
> - 事件详情：未完成事件的按钮文案是「评论，并继续接收提醒」


- [ ] **`subscribe_msg_sent_event` 对账** —— 微信不提供"查询剩余订阅次数"的接口，
      只能靠服务端事件推送事后校准。现在是"宁可少推不可多算"的保守策略，
      长期可能与微信侧漂移
- [ ] **`X-Forwarded-For` 的可信度** —— 限流取客户端 IP 优先读这个头，
      **前提是反向代理必须覆写它**（客户端可以伪造）。部署时要确认代理配置
- [ ] **`docs/tasks.md` 的状态同步** —— 任务清单是仓库内载体，没接 issue tracker
- [ ] **`global-config` 的 MyBatis-Plus 严格模式** —— 没开 `checkConfigLocation` 之类的严格校验
- [ ] **Spring Security 的白名单集中度** —— 目前白名单在 `SecurityConfig` 的常量数组里，
      以后接口多了可能要挪到配置
- [x] ~~**头像存储在本机磁盘**~~ ✅ **已改成 TOS** —— 新头像写火山引擎 TOS，
      读的时候后端从 TOS 取流；**URL 契约不变**，库里仍是 `/uploads/xxx.jpg`，
      前端 `utils/url.js` 不用改。历史本地文件只读兜底。见 ADR-0011。
- [ ] **`/uploads/**` 在白名单里** —— `<image src>` 带不了 `Authorization` 头，只能放行。
      文件名是 UUID 猜不出来，但这仍是"知道 URL 就能看图"的设计，敏感图不能这么放。
      现在桶是私有的，只有后端代理读；但接口本身仍是公开的，安全边界没有变。

- [x] **推送失败要全量留痕** —— `NotifyService.send` 原来只 catch `WxErrorException`；
      网络超时 / SDK 运行时异常不会写 `push_log`，会冒到 `EventPushListener` 只打日志。
      已由 `T-055` 修掉：所有失败（含运行时异常）都写一行 `FAILED`，`error_code` 为空，
      额度不回补；站内事件照常保留，用户无感。

---

## 📌 阶段 G 的执行状态

两份 2026-11-28 的设计拆成了 `T-055`~`T-074`（见 [`tasks.md`](./tasks.md)「阶段 G」）。
**已交付 `T-055`~`T-072`**；剩下 `T-073`（文档收口）和 `T-074`（断卡后的首页卡片）。

两个**还没做、也不该被忘记**的验证：

- [ ] **V8~V13 在真 MySQL 上跑一遍** —— H2 跑的是 `schema-h2.sql`，`V10` 改主键、`V11` 加外键
      这些只有真库认。跑之前先 `mysqldump` 备份
- [ ] **申请两个订阅消息模板**（`daily`、`break`）—— 现在 `config.js` 和
      `app.wechat.templates.*` 都是空串，授权弹窗在真机上不会出现

- **双向通知 + 按用户额度 + 推迟只能 +1 天** —— 设计见
  [`superpowers/specs/2026-11-28-bidirectional-notification-design.md`](./superpowers/specs/2026-11-28-bidirectional-notification-design.md)。
  任务：`T-055`（push_log 留痕）、`T-057`~`T-063`、`T-066`、`T-071`
- **连胜 / 豁免 / 缺卡断关系 / 关系代次** —— 设计见
  [`superpowers/specs/2026-11-28-streak-break-design.md`](./superpowers/specs/2026-11-28-streak-break-design.md)。
  任务：`T-064`（`relation` 复合主键改自增 `id` + `relation_id` 迁移，全套里风险最高的一步）、
  `T-065`、`T-067`~`T-070`、`T-072`
- 两份共用：`T-056`（四个 ADR）、`T-073`（文档收口与全量回归）

> 迁移编号已统一排成 `V8`~`V12`，两份设计各自写的 `V8/V9/V10` 会撞车，以 `tasks.md` 那张表为准。

---

## 一句话总结

**代码写完了，也已经能起服务跑通 HTTP 冒烟，但"两个真人用两台手机互相监督"这一遍还没走完。**
P0 里"真实链路验证"那 5 条是最该先做的 —— 它们能一次性暴露模板字段名、
登录链路、推送落地页这一类**只有真机能暴露**的问题。
第一轮真机联调已经抓出 4 个问题（T-027），说明这条路是对的，继续走。
