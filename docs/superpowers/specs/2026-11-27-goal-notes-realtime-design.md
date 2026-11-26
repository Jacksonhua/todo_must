# 目标留言实时化与已读回执 —— 设计

- 日期：2026-11-27
- 状态：已确认，待实现
- 范围：目标详情页（`pages/goal`）的留言流
- 非目标：事件评论、确认授权、订阅额度、微信推送、图片/语音消息、正在输入、WebSocket

## 1. 背景

现在目标详情页的留言是“打开时拉一次”：

- `GET /api/v1/goals/{goalId}/notes` 返回全量留言，按 `created_at` 正序。
- 页面 `load()` 之后调一次 `POST /api/v1/goals/{goalId}/notes/read`，把该目标下“别人写的、还没读”的留言全部标成已读。
- 对方的页面不会自动更新，必须退出再进或手动重新加载。

`goal_note` 表已经有 `read_at`，实体 `GoalNote` 也有该字段，但 `GoalNoteView` 没有把它透出来，所以发送者看不到自己的留言有没有被读。

## 2. 目标

1. 对方在目标详情页时，新留言无需退出或刷新，最多约 3 秒内出现。
2. 自己发的留言，气泡下面能看到 `未读` / `已读`。
3. “已读”的判定保持简单：**对方进入这个目标详情页即算已读**，不做滚动到某条才清的逐条判定。
4. 不新增表、不新增运行时依赖、不碰事件/额度/微信推送。

## 3. 交互语义

### 3.1 已读的判定

- 阅读者打开目标详情页 → 该目标下所有“别人写的、`read_at IS NULL`”的留言标为已读。
- 阅读者已经停留在详情页时，轮询拉到别人的新留言 → 也立刻标为已读（他“人在页面里”）。
- 阅读者不在详情页 → 留言保持未读；发送者看到 `未读`。
- 同一个目标只有两个参与者、一条留言只有一个收件人，所以单列 `read_at` 足够，不需要已读表。

### 3.2 展示

- 每个气泡下面显示时间：
  - 当天：`HH:mm:ss`
  - 非当天：`MM-DD HH:mm:ss`
  - 不显示年份。
- 只有 `mine = true` 的气泡显示已读状态：
  - `read_at` 为空 → `未读`
  - `read_at` 有值 → `已读`
- 对方写的留言只显示时间，不显示已读状态（“未读”是给发送者看的）。
- 样式沿用现有左右气泡：自己在右、对方在左；不改成整屏聊天窗口。

### 3.3 实时性

- 页面可见时每 3 秒拉一次留言列表。
- 正常网络下：
  - 新留言出现延迟 ≤ 3 秒。
  - 发送者看到“已读”的延迟 ≤ 约 6 秒（对方下一轮轮询标记 + 自己下一轮轮询拿到 `readAt`）。
- 页面隐藏（`onHide`）或卸载（`onUnload`）立即停止轮询。

## 4. 后端设计

### 4.1 DTO

`GoalNoteView` 增加 `readAt`：

```json
{
  "id": 12,
  "mine": true,
  "content": "加油",
  "createdAt": "2026-11-27T21:03:05",
  "readAt": null
}
```

- `mine = true` 时，`readAt` 表示“对方读这条留言的时刻”。
- `mine = false` 时，`readAt` 表示“我读这条留言的时刻”。
- 前端只用 `mine = true` 的 `readAt` 做展示。

改动点：

- `dto/GoalNoteView.java`：record 增加 `LocalDateTime readAt`，`of()` 传入 `note.getReadAt()`。
- `GoalNote` / `goal_note` 表不变。

### 4.2 接口

接口路径和方法不变：

```http
GET  /api/v1/goals/{goalId}/notes
POST /api/v1/goals/{goalId}/notes
POST /api/v1/goals/{goalId}/notes/read
```

- `GET`：仍然返回该目标的全量留言，按 `created_at`、`id` 正序；每条带 `readAt`。
- `POST /notes`：仍然返回刚写入的那条，`readAt = null`。
- `POST /notes/read`：保持“把该目标下别人写给我的、未读的留言全部标已读”。

不做 `afterId` 增量接口：已读状态变化发生在旧留言上，纯增量拉不到；这个产品一条目标只有两个参与者、留言量小，全量最省事。

### 4.3 并发与幂等

`GoalNoteMapper.markRead` 保持条件更新：

```sql
UPDATE goal_note
SET read_at = #{now}
WHERE goal_id = #{goalId}
  AND author_id <> #{viewerId}
  AND read_at IS NULL
```

- 重复调用没有副作用。
- 不会把作者自己的留言标成已读。
- 只能操作当前目标下的留言。
- `GoalNoteService.markRead` 仍然先 `goalAccess.requireMember`，越权返回 `40301`。
- 写接口继续走 `RateLimitInterceptor`；正常使用只在“进页面”和“页面内收到新留言”时调用，不会每 3 秒都写。

## 5. 前端设计

### 5.1 轮询

`config.js` 增加：

```js
const NOTE_POLL_INTERVAL_MS = 3000
```

`pages/goal/goal.js`：

- `onShow`：`load()` 成功后启动轮询。
- `onHide` / `onUnload`：清除定时器。
- 用 `setTimeout` 串行调度，不用 `setInterval`，避免请求叠加。
- 轮询只请求 `GET /notes`，**不重新拉 goal/items**，避免冲掉正在编辑的清单或标题。
- 使用 `request.get(url, null, { silent: true })`：后台轮询失败不弹 toast。
- 失败退避：3 秒 → 6 秒 → 12 秒，成功后恢复 3 秒。
- 轮询失败不把页面置为 `failed`，已有内容保持不动。

### 5.2 合并

- 按 `id` 合并：新留言追加，已存在的留言用服务端返回覆盖。
- 合并后按 `id` 升序排列。
- 发送成功后把 `POST` 返回的那条直接合入；轮询再拉到同一条时按 `id` 去重。
- 没有新增留言、也没有 `readAt` 变化时，不调用 `setData`，避免每 3 秒重绘。

### 5.3 已读调用

- `load()` 完成后照旧调用一次 `POST /notes/read`。
- 轮询合并时判断：是否出现了“别人写的、之前列表里没有的”留言。
  - 有 → 说明阅读者正在页面里看到了新留言，调用一次 `POST /notes/read`。
  - 没有 → 不调用。
- 本地用一个实例标记 `_readMarked` 防止重复调用：
  - 初次 `load()` 调已读成功后置 `true`。
  - 发现新的别人留言时置 `false`。
  - `false` 且列表里存在别人写的留言时调用；成功后置 `true`。
  - 失败保持 `false`，并让重试间隔按 3 秒 → 6 秒 → 12 秒退避，避免每轮轮询都打已读接口；已读请求本身静默，不打扰用户。
- 已读请求失败不阻塞留言展示。

### 5.4 时间格式

`utils/format.js` 增加 `noteTimeLabel(value, now)`：

- `value` 是后端给的 `YYYY-MM-DDTHH:mm:ss`。
- 当天：返回 `HH:mm:ss`。
- 非当天：返回 `MM-DD HH:mm:ss`。
- `now` 可选，默认 `new Date()`，方便测试固定时间。

现有的 `timeLabel()` 保留，其他页面继续用。

### 5.5 WXML / WXSS

留言循环里：

```xml
<view wx:for="{{notes}}" wx:key="id" class="note {{item.mine ? 'note-mine' : ''}}">
  <view class="note-bubble">{{item.content}}</view>
  <view class="note-time">
    {{item.timeText}}
    <text wx:if="{{item.mine}}" class="note-read {{item.readAt ? 'is-read' : ''}}">
      · {{item.readAt ? '已读' : '未读'}}
    </text>
  </view>
</view>
```

- `formatNote()` 里用 `noteTimeLabel(note.createdAt)` 生成 `timeText`。
- 补 `.note-read` / `.is-read` 的颜色；左右气泡、输入框、页面结构不动。

## 6. 错误与边界

| 场景 | 行为 |
|---|---|
| 双方同时发留言 | 按 `id` 合并，同一条只保留一份 |
| 发送成功但轮询也拉到同一条 | 按 `id` 去重 |
| 轮询失败 | 静默，按退避重试；页面已有内容不变 |
| 已读请求失败 | 静默，下一轮轮询再试 |
| 对方不在详情页 | `read_at` 保持空，发送者显示 `未读` |
| 对方在详情页但 App 切到后台 | `onHide` 停轮询；回来 `onShow` 重新 `load()` 并标已读 |
| 页面重新 `onShow` | 先停旧定时器，再 `load()`，避免重复轮询 |
| 越权标已读 | Service 的 `requireMember` 拦成 `40301` |
| 标自己的留言 | SQL 的 `author_id <> viewerId` 排除，不产生副作用 |
| 目标留言很多 | 当前为 MVP 全量；若单目标留言量明显增长，再评估 `afterId` + 已读回执游标 |

## 7. 测试

### 后端

- `GoalNoteView.of()`：作者是自己时 `mine = true`，并带上实体的 `readAt`。
- `GoalNoteService.list()`：返回的视图包含 `readAt`。
- `GoalNoteService.markRead()`：仍然只操作当前目标、只标别人写的、重复调用无副作用。
- 现有测试里对 `GoalNoteView` 构造参数的断言同步更新。

### 前端

- `noteTimeLabel()`：当天只返回时分秒；跨天返回月日 + 时分秒。
- 留言合并：新留言追加、旧留言 `readAt` 更新、重复 id 去重、顺序按 id。
- 轮询拉到别人新留言时调用一次已读；没有新留言时不重复调用。
- 轮询失败不把 `failed` 置为 `true`。
- 发送后返回的留言直接合入列表。

测试不依赖真实定时器：把“轮询一次”拆成可单独调用的方法，调度逻辑只负责 `setTimeout` 包装。

## 8. 文档同步

- `docs/API.md`：留言对象补 `readAt`；说明 `readAt` 的语义。
- `docs/SPEC.md` §3.1：补“发送者可见未读/已读；对方进入详情页即已读”。
- 不改 `docs/tech-stack.md`：没有新增依赖。

## 9. 拒绝的方案

| 方案 | 拒绝原因 |
|---|---|
| WebSocket 推送 | 当前部署形态未定，需要 `wss`、socket 合法域名、多实例广播；两人留言量用不上 |
| 长轮询 | 后端要异步 Servlet/`DeferredResult`，连接和超时更复杂，收益不明显 |
| 滚动到某条才标已读 | 语义已改为“对方进来就算已读”；逐条可视区域监听增加复杂度和测试成本 |
| 按 id 批量标已读 | 现有“进页面全部标已读”已经满足语义，不需要新接口 |
| `afterId` 增量拉取 | 已读状态会变的是旧留言，纯增量拿不到；全量在当前规模更简单 |
| 把已读写在 `GET` 里 | `GET` 不应产生副作用，且轮询会变成写操作 |

## 10. 风险与后续

- 全量轮询在留言量很大时会浪费带宽；当前两人场景可接受，后续可改为“新留言游标 + 已读回执游标”。
- 已读回执依赖客户端上报；成员可以直接调接口提前标已读，属于可接受的弱一致性。
- 轮询间隔写进 `config.js`，后续可根据真机耗电/流量调整。
- 上线顺序：**先发后端、再发小程序**。旧小程序不认 `readAt`，会忽略该字段，
  仅表现为看不到已读状态；后端先上线可避免新前端调不到 `/notes/read`。
