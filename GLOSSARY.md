# 双人 Todo

A WeChat mini program where one person commits to a daily goal and another holds them to it.
Forming a relation makes one of them the supervisor of the other's goal chain; the chain can
never lapse, and the supervisor's explicit confirmation is what allows them to be notified.

## Language

**关系 (Relation)**:
A directed pairing of two people — one supervisor, one supervised. It is simultaneously one goal
chain and one contract. Forming a relation is what puts a chain into someone's hands.
_Avoid_: 队伍、对、搭档

**关系代次 (Generation)**:
The Nth stretch of the same `(supervised, supervisor)` pair. Breaking the contract and re-accepting
an invitation starts generation N+1; old generations stay readable but never come back.
At most one generation is `ACTIVE` at a time.
_Avoid_: 版本、轮次、重启

**监督者 (Supervisor)**:
The one who watches the other person's goal chain, comments on their completions, grants them
subscription quota, and receives the notifications. A supervisor holds no goal of their own
within the relation.
_Avoid_: 队长、上级、发起人、订阅方

**被监督者 (Supervised)**:
The one who owns the goal chain within a relation, completes its goals, and thereby triggers the
notifications the supervisor receives.
_Avoid_: 队员、下属、被观察者、打卡方

**目标链 (Goal Chain)**:
A person's unbroken sequence of goals within one relation. Exactly one goal is current at a time,
and completing it requires committing the next one, so the chain cannot lapse.
_Avoid_: 清单、任务列表、待办清单、每日任务

**当前目标 (Current Goal)**:
The single goal a person is currently on, in one relation. It belongs to that person, not to the
relation. It has a due date: if it is still not completed at 21:00 on the due date, that produces
a "not completed" event. It can still be completed late, after the due date, and it can be
postponed before then.
_Avoid_: 今日任务、当前任务、待办项、任务

**打卡 (Completion)**:
The act of completing the current goal *and* committing the next one, as one atomic action.
Carries an optional note.
_Avoid_: 完成任务、勾选、签到、完成记录

**改期 (Postponement)**:
The supervised declaring that the current goal will not happen today, which moves it to
**tomorrow** — one day, not a date picked by the user: the server computes `today + 1`
(ADR-0008). It produces an event that is pushed to the supervisor and spends one unit of the
supervisor's daily quota. The goal chain carries on to the new date.
_Avoid_: 跳过、请假、延期、顺延

**豁免 (Immunity)**:
One "miss doesn't count" card. A new relation starts with one; every 7 consecutive performed days
grants or refreshes one (never stacked). When a day would be missed, the card is spent automatically
and the streak continues — the day is covered, not erased. It expires 7 days after it is granted, and
spending it only ever produces an in-app message.
_Avoid_: 复活卡、保护卡、免死金牌

**断卡 (Break)**:
The contract ending because a day was missed and no immunity was left. The relation becomes
`BROKEN`, its active goals are terminated, and both sides get an in-app message stating who missed;
the WeChat push is attempted from each side's own quota. History stays readable, and
re-accepting an invitation starts a new generation.
_Avoid_: 解约、违约、结束关系

**事件 (Event)**:
One "completed", one "not completed", or one "postponed" in a relation. Every event has exactly
**one receiver** (`receiver_id`): usually the supervisor, but the supervised also gets reminders
(the 21:00 nudge, "your invitation was accepted"). The same fact can therefore be two rows —
one per receiver. Only the supervisor's own copy can be confirmed; the supervised's reminder is
informational.
_Avoid_: 消息、通知、推送、记录

**评论 (Comment)**:
The supervisor's response to an event. Available on every event, whether it reports a completion
or a missed goal.
_Avoid_: 留言、回复、评价

**确认 (Confirmation)**:
Commenting on an event *and* authorising yourself to be notified of what follows, as one action.
It adds one unit of subscription quota, and it means the same thing whether the event reports a
completion or a missed goal.
_Avoid_: 已读、点赞、同意、订阅

**订阅额度 (Quota)**:
The number of pushes a given user still has for the single WeChat template.
Each grant adds one; each push attempt spends one from the receiver's own pool. One template means
one pool: there is no separate `break` quota any more (ADR-0010). Dissolving a relation does not
clear it: quota is the user's own subscription authorization, not a property of a relation.
_Avoid_: 消息次数、推送余额、授权 token、剩余订阅

**推送 (Push)**:
One attempt to deliver an event to the supervisor's WeChat. When the quota is empty or the send
fails, the event does not disappear: it stays inside the app for the supervisor to come and read.
_Avoid_: 发送、下发、消息

**推送模板 (Push Template)**:
The single WeChat subscribe-message template "服务状态提醒" (`daily` in config), used for every
notification: invitation accepted, 21:00 reminder, completion, postponement and relation broken.
One template can only send one message per authorization, so there is exactly one quota pool
(ADR-0010). It is requested in the same tap that creates or accepts the relation.
_Avoid_: 消息类型、模板一、模板二
