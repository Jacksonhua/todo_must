# API 清单

REST · 前缀 `/api/v1` · 统一响应 `{ code, msg, data }` · 认证：`Authorization: Bearer <jwt>`

## 当前用户

```
POST /users/profile
  body: { nickname?, avatarUrl? }     // 都可空；avatarUrl 是 /uploads/ 相对路径
                                      // （传绝对地址也行，服务端会还原成相对路径再入库）
  → data: { userId, nickname, avatarUrl }   // avatarUrl 为相对路径

POST /users/avatar                   (multipart，字段名 file)
  → data: { url }                    // **相对路径**，如 /uploads/xxx.png；前端用 BASE_URL 拼绝对地址
```

> 微信的 `chooseAvatar` 给的是**手机本地临时路径**，必须上传上来才能存。
> 服务端只接受 `/uploads/` 开头的路径（防止客户端塞任意 URL）。
> 上限 2MB，只接受 png/jpg/jpeg/gif/webp。
>
> **实现说明（接口契约不变）**：文件实际存在火山引擎 TOS，`/uploads/**` 由后端
> 从 TOS 取流后返回；小程序仍然直接访问 `BASE_URL + /uploads/xxx.png`，不需要改。
> 历史本地文件继续只读兜底，库里不用迁移。详见 ADR-0011。

## 认证

```
POST /auth/login
  body: { code, nickname? }           // wx.login 拿到的临时 code（5 分钟有效、一次性）；nickname 可选
  → data: { token, userId, nickname, avatarUrl }

GET  /auth/me
  → data: { userId, nickname, avatarUrl }
```

> 令牌有效期 7 天，**无 refresh token**（过期就重新 `wx.login`，微信端静默）。
> 载荷只放 `userId`，**不放 openid**。`session_key` 只存 Redis，**不落 MySQL**。

## 建立关系（有向：被监督者发起，监督者接受）

```
POST /relations/invitations
  body: { title, items?, grantedDaily }
  → data: { code, expiresAt, goalTitle }
  // 当前用户 = 被监督者；title = 他的第一个目标（≤20字）
  // grantedDaily：这一次点击里拿到的订阅授权，加在被监督者自己名下
  // 邀请码只在**当天**有效（到今晚 24:00）；分享卡片文案："XX 想请你监督 TA，TA 的目标是「…」"

GET  /invitations/{code}
  → data: { nickname, avatarUrl, goalTitle, expiresAt, joined }   // 分享卡片落地页
  // joined = true：当前用户已经接受过，且关系仍在进行中 —— 前端直接回首页
  // 当前用户接受过但关系已断/解散 → 40907；被**别人**用过 → 40902；已过期 → 40905

POST /invitations/{code}/accept
  body: { grantedDaily: boolean }   // 前端先调 wx.requestSubscribeMessage，再带结果上来
  → data: { relation: { supervisedId, supervisorId },
             goal: { id, title, dueDate } }        // 初始目标，到期日 = 今天
  // 接受 + 建关系 + 创建初始目标 + 授权为 true 时额度 +1
  // 额度加在**监督者自己**名下
```

> **并发保护**：邀请码用 `UPDATE ... WHERE used_by IS NULL` 原子占用，
> 返回 0 表示已被别人接受（40902）。关系插入撞上联合主键则返回 42205。
> 整个动作在一个事务里，任何一步失败全部回滚。
**约束**：一个 `code` 只能被接受一次；过期（当天 24:00）返回业务错误；
同一个监督者重复提交是**幂等**的 —— 关系还在就直接返回现状，不重复加额度/建目标/发事件；
`grantedDaily` 为 `false` 也能接受，只是不加额度（后续通知降级站内）。

## 关系与目标链

```
GET    /me/relations
  → data: {
      asSupervised: [ { supervisorId, supervisorNickname, supervisorAvatarUrl,
                        currentGoal: { id, title, dueDate, status } | null,
                        streakCount, immunityExpiresAt } ],
      asSupervisor: [ { supervisedId, supervisorId, supervisedNickname, supervisedAvatarUrl,
                        currentGoal: { id, title, dueDate, status } | null,
                        remainingCount, unreadCount,
                        daysSinceLastCheckin,          // null = 对方从未打卡
                        streakCount, immunityExpiresAt } ],
      broken: [ { supervisedId, supervisorId, counterpartNickname, counterpartAvatarUrl,
                  iAmSupervised, generation, streakCount, immunityExpiresAt } ]
      // broken = 已经断卡的关系（只读）。断卡后它不出现在上面两组里，但首页要能说明白
    }
```

> **两组里"对方"的身份相反**：作为被监督者时对方是监督者，作为监督者时对方是被监督者。
> `daysSinceLastCheckin` 只在 `asSupervisor` 侧有意义 —— 那是"对方在这条关系里多久没打卡"，
> 对应首页的"对方已 N 天未打卡"提示（断链时显式暴露，不静默）。
> `currentGoal` 为 `null` 表示这条链**断了**（没有进行中的目标）。
> `asSupervisor` 里的 `supervisorId` 就是**当前用户自己** —— 看着冗余，但前端拼
> `/relations/{supervisedId}/{supervisorId}` 这类链接时需要完整的有序对。
>
> **所有 `*avatarUrl` 都是相对路径**（`/uploads/xxx.jpg`）。
> 后端不拼域名/协议：反向代理后 Tomcat 看到的是 HTTP，拼出来就是 `http://...`，
> 小程序会按混合内容拦掉；换域名/协议时后端也不用跟着改。
> 前端统一用 `utils/url.js` 的 `absolute()` + `config.BASE_URL` 拼绝对地址再塞进 `<image src>`。
> 对象存储的桶、AK/SK 都藏在后端，接口和前端都看不到；换桶/换云厂商不影响这个契约。

DELETE /relations/{supervisedId}/{supervisorId}
  // 任一方都可调用：被监督者 = 结束这条链；监督者 = 停止监督
  // → status=已解散, 该链上未完成的目标 status=已终止；历史事件与打卡记录保留
  // 额度**不清零**：按用户 + 模板记，是用户自己的微信授权，不属于某条关系
  // 用【有序对】定位：一个人可以同时被多个人监督，只给一个 id 会有歧义

GET    /relations/{supervisedId}/{supervisorId}/current
  → data: { id, title, dueDate, status } | null     // null = 链断了

GET    /goals/{goalId}
  // 目标详情（首页卡片点进来的页面）。段内双方都能看。
  → data: { id, supervisedId, supervisorId, title, dueDate, status, completedAt,
  // consecutivePostpones：这条关系已经连续推迟几次；>=1 表示再推就是第 2 次（当天算缺卡）
            canCheckIn, canEditItems, canTickItems,
            items: [ { id, title, important, urgent, repeatDaily, done } ],
            itemTotal, itemDone }
  // canCheckIn / canEditItems / canTickItems 是【服务端算好的】"这个人现在能做什么"：
  //   只有目标归属人有写权限；勾选还要求到期日 ≤ 今天（和打卡同一条线）

PUT    /goals/{goalId}/items
  body: { items: [ { id?, title, important, urgent, repeatDaily } ] }   // 0~5 项
  → data: [ { id, title, important, urgent, repeatDaily, done } ]
  // **整体提交**：有 id 的改文字和标记（保留 done），没 id 的新增（done=false），
  //   没出现在提交里的删除。编辑【不受日期限制】—— 明天那份也能改措辞。
  // 校验：不是归属人 40302 · 目标已完成 40901 · 超过 5 项 40002 · 空标题 40001

PATCH  /goals/{goalId}/items/{itemId}
  body: { done }                      // 只会是 true；**勾上之后不能取消**
  → data: { id, title, important, urgent, repeatDaily, done }
  // 只能勾【已到期】的目标：到期日 > 今天 → 42211
  // itemId 必须属于这条目标，否则 40406（防跨目标越权）
  // 已完成的再勾一次 = 幂等成功；已完成的想取消 → 40906
  // 服务端只往库里写 true，从不写 false —— 并发下也不会把已勾的改回去

POST   /relations/{supervisedId}/{supervisorId}/goals
  body: { title }                     // ≤ 20 字；仅当该关系下没有进行中的目标时可调用（补建兜底）
  → data: { id, title, dueDate, status }
  // 只有【目标归属人】（被监督者）能定自己的目标 —— 监督者调用返回 40302

POST   /goals/{goalId}/complete
  body: { note, nextTitle, grantedDaily }   // nextTitle 必填（链不可断）；note 可空
  // grantedDaily：这一次点击里拿到的「日常」订阅授权，加在**被监督者自己**名下
  // （明天 21:00 的提醒推给他）；不传或 false 只是不加额度，打卡照常成功
  // 客户端打卡页**不再显示**这个输入框：默认传当前目标的标题，
  // 打完卡直接进下一条目标（nextGoal.id），并打开标题编辑器 —— 标题和清单在那里改。
  → data: { completionId, nextGoal: { id, title, dueDate, status } }
  // 完成当前目标 + 同时接上下一个目标 + 产生「完成」事件，一个事务
  // 下一个目标的到期日 = max(当前到期日+1, 今天)，由服务端算，客户端没资格决定
  // 校验：目标不存在 40402 · 不是自己的目标 40302 · 已完成 40901 · 没填下一个目标 42201
  //      · **到期日还没到 42211**（今天打完卡后当前目标就是明天那条，不能接着打）

POST   /goals/{goalId}/postpone
  body: { title? }                    // 不再接收日期：新到期日 = 今天 + 1，服务端算
  → data: { id, title, dueDate, status }
  // 旧目标置为「已改期终止」+ 接上新目标 + 产生一条「改期」事件
  // 传了 newDueDate（老客户端）或目标还没到期 → 42212
  // 改期事件推给监督者、消耗 1 次 daily；21:00 那条未确认的「未完成」自动结案（额度不补回）

POST   /goals/{goalId}/title
  body: { title }                     // 必填，≤ 20 字
  → data: { id, title, dueDate, status }
  // 只改标题：不动到期日、不产生事件、不推送
  // 打卡后当前目标是「明天那一条」，用这个接口改措辞
  // 校验：不存在 40402 · 不是自己的 40302 · 已完成 40901 · 空标题 40001

GET    /goals/{goalId}/notes
  → data: [ { id, mine, content, createdAt, readAt } ]     // 按时间正序，段内双方都能看
  // readAt：`mine=true` 时是对方读过这条留言的时刻；`mine=false` 时是当前用户读过它的时刻。
  // 前端只在自己写的留言上显示「未读 / 已读」

POST   /goals/{goalId}/notes
  body: { content }                   // 必填，≤ 255 字
  → data: { id, mine, content, createdAt, readAt }
  // 目标留言：**双方都能写**，和「事件评论 + 确认授权」是两回事
  // 不加额度、不改 event.confirmed_at、不推送 —— 它没有任何业务后果

POST   /goals/{goalId}/notes/read
  → data: null
  // 打开详情页时调：把这个目标下「别人写给我、还没读」的留言全部标为已读
```

**约束**：`nextTitle` 必填，空则 400 —— 链不可断。`nextTitle` ≤ 20 字。

## 收件箱（两个视角）

```
GET  /events?unread=true&page=1&size=20
  → data: { list: [ { id, type, goalTitle, note, createdAt, readAt, confirmedAt,
                       counterpartNickname, counterpartAvatarUrl,
                       goalCompletedAt, lateCompletion, receiverId, actionable } ],
             total, page, size }
  // 只返回"发给我的"事件（按 receiver_id 过滤）；别人的事件一律 40301
  // counterpart* 是**相对收件人**的对方：监督者看到的是被监督者，被监督者收到提醒时看到的是监督者
  // actionable：「等我处理」的才是 true —— 只有发给监督者的行算；自提醒是消息
  // goalCompletedAt：这条目标最终完成的时刻（「未完成」事件非空 = 后来补上了）
  // lateCompletion：完成事件是不是补打卡（完成时刻晚于到期日 21:00）

GET  /events/feedback?size=50
  → data: [ { id, type, goalTitle, createdAt, confirmedAt, counterpartReadAt,
               supervisorNickname, supervisorAvatarUrl,
               comments: [ { id, content, createdAt } ] } ]
  // 我是被监督者时收到的「对方回应」：监督者评论过或确认过的事件
  // 按最近一次回应倒序；counterpartReadAt = null 表示未读
  // 监督者评论/确认后，这一列会被重置为 null

GET  /events/badge
  → data: { pendingCount, feedbackUnreadCount }
  // 收件箱 tab 角标：待处理（收件人是我、且我是监督者、还没确认的）+ 对方回应未读
  // **不是未读数**：看过了但没确认，仍然算待处理。被监督者自己那条提醒不算待处理。
  // 21:00 判未完成、后来被补打卡结案的那条不算。

GET  /events/{eventId}
  → data: { id, type, goalTitle, note, completedAt, createdAt, confirmedAt,
            supervisedNickname, supervisedAvatarUrl, canInteract,
            goalCompletedAt, lateCompletion,
            comments: [ { id, content, createdAt } ] }
  // 段内双方都能看；canInteract 只有监督者为 true

POST /events/{eventId}/interactions        // 只有监督者
  body: { content, grantedDaily }     // 一次调用同时完成"处理"和"授权"
  //   content      → 追加一条 comment（可为空）
  //   处理         → confirmed_at=now（幂等；评论/确认都算处理过，待办/角标据此清除）
  //   授权         → 只有 grantedDaily=true 才给**监督者自己**的 daily +1
  //   grantedDaily=false（没配模板 / 用户拒绝）也清待办，但不加额度 —— 账不能假
  → data: { confirmed: boolean, remainingCount }   // remainingCount = 我的 daily 余额

POST /events/{eventId}/read
  → data: {}
  // 谁调用就写谁的已读：监督者写 read_at，被监督者写 supervised_read_at
```

> **21:00 之后再补打卡**：会先有一条「未完成」事件，再有一条「完成」事件 ——
> 两条都推送、都各自确认（每条推送一次授权，额度模型不变）。
> 未完成事件带 `goalCompletedAt`（前端显示「后来补上了」），
> 完成事件 `lateCompletion=true`（前端显示「补打卡了」）。
>
> 补打卡时，后端会把同一目标下**未确认**的未完成事件自动标为已读（不再进未读角标），
> 但**仍可评论**；**确认会被忽略** —— 那条提醒已经过期，再确认等于给无效提醒补额度，
> 而且微信的一次性订阅必须用户自己点，服务端不能代确认。

## 微信模板

只有一个模板：微信后台的「服务状态提醒」（模板编号 28581）。
日常提醒、断卡通知共用它 —— 一次性订阅一次只能发一条，所以也只能有一个额度池。

```
thing1  = 服务名称 ← 目标标题（DB 已限 20 字）
thing2  = 客户名称 ← 对方昵称（截断到 20 字）
phrase3 = 当前状态 ← 已完成 / 未完成 / 已改期 / 已接受 / 已断卡（≤ 5 个汉字）
thing4  = 备注     ← 时间
page    = 落地页路径，必须与 app.json 一致
```

- 打卡心得**不进模板**。
- `wx.requestSubscribeMessage` **必须**在用户点击回调里调用 —— 生成邀请码、接受邀请、
  打卡、评论并确认，这四个点击各自申请一次（统一走 `utils/subscribe.js`）。
- 一次最多传 5 个模板 id；本项目只用 1 个。
