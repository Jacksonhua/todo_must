# 连胜、豁免与断卡；关系代次 —— 设计

- 日期：2026-11-28
- 状态：已记录，待拆分任务
- 范围：双人关系的每日契约、缺卡判定、豁免、断卡、关系代次
- 非目标：新增微信推送类型（通知矩阵沿用 `2026-11-28-bidirectional-notification-design.md`）；连胜排行榜/成就系统
- 关联文档：[双向通知设计](./2026-11-28-bidirectional-notification-design.md)（收件人、按用户额度、推迟 +1 天）

## 1. 背景与目标

现在「漏打」只是**目标链停住**（ADR-0005），关系还在。用户要把它升级成真正的契约：

- 双方每天都要履约：被监督者完成/推迟，监督者确认
- 缺卡就**断关系**（不是断链）
- 连续履约 7 天给一次豁免，防止一次失误直接归零
- 断卡后重新建立 = 新关系（新代次）

## 2. 定义

| 词 | 含义 |
|---|---|
| **关系代次** | 同一对 `(被监督者, 监督者)` 的第 N 段关系。断卡后重新接受邀请 = 新代次 |
| **连胜日** | 这一天关系「履约成功」：完成+确认 / 推迟+确认 / 豁免覆盖 |
| **缺卡** | 被监督者当天没完成也没推迟；或完成/推迟了但监督者没确认；或连续第 2 次推迟 |
| **豁免** | 一张「缺卡免死金牌」，自动消耗，消耗当天不算断 |
| **断卡** | 无豁免可用的缺卡 → 关系结束（`status = BROKEN`） |

## 3. 每日规则（已确认）

1. **缺卡断关系**，不是断链。
2. **每连续 7 天**获得 1 张豁免：
   - 不能叠加（最多 1 张）
   - 有效期 7 天，过期作废
   - 自动消耗
   - 消耗时发**站内消息**（不推微信）
   - **新关系（每个新代次）赠送 1 张**，有效期 7 天，覆盖前 6 天
3. **推迟当天算履约**：主动推迟就是打卡，维护契约。
4. **连续 2 天推迟 = 缺卡**：第 1 天算履约，第 2 天算缺卡（有豁免就消耗，没有就断）。
5. **重新建立 = 新关系**：旧代次保留，新代次从 0 开始，重新送 1 张豁免。

> **「通知不增」的口径**：不新增微信推送类型，仍是完成 / 未完成 / 推迟 / 邀请被接受。
> 豁免消耗、断卡只发**站内消息**，不调 `requestSubscribeMessage`、不消耗订阅额度。

## 4. 一天的履约判定

以「到期日」为一天，日界 = 当天 23:59（Asia/Shanghai）。

| 当天发生 | 判定 |
|---|---|
| 完成 + 监督者确认 | ✅ 履约，连胜 +1 |
| 推迟（非连续第 2 次）+ 监督者确认 | ✅ 履约，连胜 +1 |
| 完成/推迟，但监督者没确认 | ❌ 监督者缺卡 |
| 没完成也没推迟 | ❌ 被监督者缺卡 |
| 连续第 2 次推迟 | ❌ 被监督者缺卡（第 1 天已算过） |
| 缺卡但有豁免 | 🛡 消耗豁免，连胜继续（当天算「已覆盖」） |
| 缺卡且无豁免 | 💔 断卡 |

补充：

- **21:00 之后的完成**：只要在 23:59 前，算当天履约（21:00 那条只是催促）
- **23:59 之后的补打**：不恢复当天连胜；当天已按缺卡结算
- 被监督者没完成时，监督者没有可确认的事件，**不双罚**
- 监督者只评论不确认：`interact` 现在会写 `confirmed_at`（T-051），算已确认

## 5. 监督者确认截止（待拍板）

两个选项：

| 选项 | 含义 | 代价 |
|---|---|---|
| **A. 当天 23:59** | 和「一天」对齐，结算简单 | 23:50 才完成的话只给 9 分钟 |
| **B. 完成/推迟后 24 小时** | 更公平 | 结算要等窗口关闭，跨天、实现复杂 |

建议 **A**：契约就是要当天闭环；21:00 的催促到 23:59 有 3 小时，够用。选 B 的话结算任务要改成「滚动窗口」，复杂度明显上升。

## 6. 豁免

- 获得：连续第 7、14、21… 个履约日
- 初始赠送：每条新关系创建时 1 张，7 天有效
- 上限：1 张（不叠加）
- 第 7 天里程碑时如果已有一张：**把有效期刷新为 7 天**（不叠加、不浪费）
- 消耗：缺卡结算时自动消耗，发站内消息「用掉一张豁免卡，关系保住了」
- 过期：未使用满 7 天自动失效，发站内消息（可选）

## 7. 推迟

- 推迟只允许「今天 → 明天」（见通知设计 §6）
- 推迟当天算履约，连胜 +1，`consecutive_postpones + 1`
- 正常完成 / 豁免覆盖：`consecutive_postpones = 0`
- 连续第 2 次推迟：
  - 前端先弹确认：「这是连续第二次推迟，今天会算缺卡，确定？」
  - 确认后照常推迟，但当天按缺卡结算
  - 有豁免就消耗；没有就断卡
- 监督者仍需确认推迟事件，否则算监督者缺卡

## 8. 断卡

- 结算时缺卡且无豁免：
  - `relation.status = BROKEN`
  - 该代次下 ACTIVE 的目标置 `TERMINATED`
  - 给双方各发一条**站内消息**（不推微信）
  - 首页卡片变成「关系已断」（带重新邀请入口），不再参与打卡、收件箱、待处理角标
  - 旧代次的历史保留（只读）
- 断卡后：
  - 被监督者重新生成邀请码 → 监督者接受 → **新代次**
  - 新代次连胜从 0 开始，赠送 1 张豁免
  - 旧代次的 `goal/event/completion` 全部保留，归属旧 `relation_id`

## 9. 关系代次数据模型（按你的建议）

### 9.1 `relation`

```sql
relation (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  supervised_id BIGINT NOT NULL,
  supervisor_id BIGINT NOT NULL,
  generation    INT NOT NULL,              -- 第几段关系，从 1 开始
  status        TINYINT NOT NULL,          -- 1-ACTIVE 2-DISSOLVED(手动) 3-BROKEN(断卡)
  streak_count  INT NOT NULL DEFAULT 0,
  consecutive_postpones INT NOT NULL DEFAULT 0,
  immunity_expires_at DATETIME NULL,
  last_settled_on DATE NULL,
  created_at, updated_at,
  UNIQUE KEY uk_relation_generation (supervised_id, supervisor_id, generation),
  KEY idx_relation_active (supervised_id, supervisor_id, status)
)
```

- 同一对 `(supervised_id, supervisor_id)` 同时**只有一条 ACTIVE**
- `selectByPair` 返回 ACTIVE 那条；没有就返回 null
- 断卡/手动解散只改当前代次，不删历史

### 9.2 其他表

- `goal` 增加 `relation_id`，外键指向 `relation.id`；`supervised_id/supervisor_id` 保留（查询方便，冗余）
- `event` 增加 `relation_id`；收件箱/待处理只统计 ACTIVE 关系的事件
- `invitation` 接受时记录 `relation_id`（可选，方便追溯）
- `completion`/`goal_item`/`goal_note`/`comment` 不直接挂 relation（通过 goal/event）
- `relation.remaining_count` 退役（额度改成按用户，见通知设计 §5）

### 9.3 接受邀请

- `generation = 该对关系的 MAX(generation) + 1`
- 插入新 `relation`（ACTIVE），创建初始目标，赠送 1 张豁免
- 旧代次保持 BROKEN/DISSOLVED，不参与任何 ACTIVE 查询

## 10. 结算任务

- `StreakSettlementScheduler`，每天 **00:05**（`app.schedule.streak-settlement-cron`）
- 扫描 ACTIVE 关系，结算「昨天」：
  1. 找 `goal.due_date = 昨天` 的目标
  2. 判定完成 / 推迟 / 未完成 + 监督者确认
  3. 连续推迟计数
  4. 缺卡 → 有豁免就消耗，否则断卡
  5. 履约 → `streak_count + 1`；每 7 天里程碑给/刷新豁免
  6. 写 `last_settled_on`，幂等（重复执行不重复结算）
- 单条关系失败不影响整批；日志留痕

## 11. 前端/接口

- 首页卡片显示：连续 N 天、豁免状态（有/无、到期时间）
- 关系详情/我的页：当前代次的连胜、豁免、断卡记录
- 断卡后首页显示「关系已断」卡片 + 重新邀请入口
- 推迟第 2 次前弹确认
- 结算/豁免/断卡只发站内消息，**不新增微信推送类型**

## 12. 迁移

- `V8`：`relation` 加 `id/generation/status/streak_count/consecutive_postpones/immunity_expires_at/last_settled_on`；旧行 `generation=1`
- `V9`：`goal`/`event` 加 `relation_id`，按 pair 回填；加外键；`goal` 去掉旧的复合外键
- `V10`：`EventType` 加 `INVITATION_ACCEPTED`（来自通知设计）；`RelationStatus` 加 `BROKEN`
- 通知设计的 `user_push_quota` 与 `event.receiver_id` 同批或先后迁移
- H2 `schema-h2.sql` 同步

## 13. 测试

- 履约：完成+确认 → 连胜 +1
- 缺卡：未完成 / 未确认 / 连续 2 次推迟
- 豁免：初始赠送、7 天获得、不叠加、刷新、自动消耗、过期
- 断卡：`status=BROKEN`、目标 TERMINATED、双方站内消息、旧代次保留
- 代次：同对关系重新接受 → generation+1；旧 ACTIVE 查询不再返回旧的
- 结算幂等：同一天跑两次只结算一次
- 边界：23:59 前完成算履约；之后补打不恢复

## 14. 开放问题

1. **监督者确认截止**：当天 23:59（建议 A）还是 24 小时
2. 23:59 后的补打：不恢复连胜（建议）
3. 连续第 2 次推迟：弹确认后允许（建议）还是直接拒绝
4. 新代次是否也送 1 张初始豁免（建议送，和「新关系」一致）
5. 断卡后旧事件在收件箱里是否还展示（建议只读、不占待处理角标）

## 15. 验收标准

- Given 今天完成且监督者 23:59 前确认，Then 连胜 +1
- Given 今天没完成，Then 缺卡；有豁免则消耗、连胜继续；没有则断卡
- Given 连续第 2 天推迟，Then 当天算缺卡，走豁免/断卡
- Given 连续 7 天履约，Then 获得/刷新 1 张豁免
- Given 断卡，Then 关系 BROKEN、目标终止、双方站内消息；重新接受邀请 generation+1
- Given 新代次，Then 连胜 0、赠送 1 张豁免
