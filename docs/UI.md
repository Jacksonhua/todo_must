# 视觉规范

原生小程序没有 UI 框架，所以设计系统**只落两处**：
`miniprogram/app.wxss`（变量 + 通用类）和本文件（规则）。
页面只**组合**通用类，不重新造轮子。

## 1. 颜色

| 角色 | 值 | 用在哪 |
|---|---|---|
| 品牌色 | `#5b6cff` → `#8a5bff` 渐变 | 主按钮、渐变头图、"我的"一侧的小圆点 |
| 监督侧 | `#ff7a59` → `#ffb25b` 渐变 | "我监督的"一侧、主行动按钮 |
| 文字 | `#141824` / `#5c6172` / `#9aa0b0` | 标题 / 正文 / 辅助 |
| 背景 | `#f5f6fb` | 页面底色 |
| 卡片 | `#ffffff` | 卡片面 |
| 语义 | 成功 `#22c07d` · 警告 `#f5a524` · 危险 `#e5484d` | 标签、状态 |

**两侧要用不同色**：一眼分清"我的目标"和"我监督的"，是这个页面最重要的信息结构。

> **原生 TabBar 的颜色也必须跟着这套走** —— 它在 `app.json` 里，`app.wxss` 的变量管不到它。
> 现在：未选中 `#9aa0b0`（= `--ink-3`）、选中 `#5b6cff`（= `--brand`）、
> 背景 `#ffffff`、分隔线用浅色（`borderStyle: "white"`）。
> 改了品牌色**记得同步改 `app.json`**，否则会出现"页面是靛蓝、tab 选中是另一个蓝"。

## 2. 圆角 / 阴影 / 间距

- 圆角：卡片 `32rpx` · 容器 `24rpx` · 小块 `14rpx` · 胶囊 `999rpx`
- 阴影：`0 12rpx 32rpx rgba(24,30,60,.07)`（卡片）· `0 4rpx 16rpx rgba(24,30,60,.05)`（轻）
- 间距：8 / 12 / 16 / 24 / 32 / 40 / 48
- 页面左右留白 **24rpx**（卡片自己带 margin），卡片内边距 **32rpx**

## 3. 排版

| 类 | 字号 | 用途 |
|---|---|---|
| `.display` | 44rpx / 700 | 渐变头图主标题、头像旁昵称 |
| `.title` | 34rpx / 600 | 卡片标题 |
| `.body` | 28rpx | 正文 |
| `.meta` | 24rpx / 灰 | 辅助说明 |
| `.muted` | 26rpx / 灰 | 弱提示 |

行高 1.6。

## 4. 通用组件类

```
.card            白色圆角卡片 + 阴影
.card-pad-lg     大内边距（表单类）
.row .grow .row-between   布局
.section .section-title   分组（小圆点 .dot-brand / .dot-accent）
.goal-box        目标块（.accent 变体给监督侧）
.pill            标签（.pill-ok / .pill-warn / .pill-danger / .pill-accent）
.btn .btn-primary .btn-accent .btn-ghost .btn-quiet .btn-danger
.btn-block .btn-small
.avatar .avatar-lg .avatar-sm
.empty .empty-card .empty-emoji .empty-title .empty-text
.fade-in         入场动效
```

**按钮必须给按压反馈**（`.btn:active` 已带缩放）—— 静态界面在手机上很"木"。

## 5. 头像兜底

大部分人不设微信头像。**没头像就显示昵称第一个字 + 稳定配色**：

```js
const avatar = require('../../utils/avatar.js')
const face = avatar.avatarOf(nickname, userId)
// face.initial / face.background
```

- 首字按**码点**取（emoji 不能劈成半个）。
- 配色由 id 决定 → 同一个人每次进来颜色一致，不会闪。

## 6. 文案原则

- **面向用户**，不是面向开发者。后端的 `message` 是给开发者看的（会带 id），用户文案在
  `utils/errors.js` 里按错误码映射。
- 空态要给**下一步**："还没有搭子" + 一句解释 + 一个按钮。不要只写"暂无数据"。
- 断链要**说出来**："链断了 —— 你和 XX 之间还没有当前目标"，不要安静地不显示。
- 时间说人话："今天到期" "已经 3 天没打卡"，不要甩 ISO 字符串。

## 6. 微信昵称与头像

**平台限制**：`wx.getUserProfile` / `wx.getUserInfo` 都已废弃，现在只返回匿名数据；
`code2Session` 也只给 `openid` / `session_key` / `unionid`，**没有昵称**。
所以**静默获取昵称头像是不可能的**。

现行方案是**头像昵称填写能力**，但**必须有用户手势**：

| 控件 | 行为 |
|---|---|
| `<input type="nickname">` | **自动预填**微信昵称 —— 用户点一下就能选，**不用打字** |
| `<button open-type="chooseAvatar">` | 一键从微信资料里选头像 |

**我们的做法**：

1. **没有登录页，也没有「进入」按钮** —— 打开就是首页（先显示骨架屏），
   请求层在没有令牌时自动 `wx.login` + `/auth/login`，并发的请求共用同一次登录。
   > 原则：**用户不需要做决定的地方，就别给他按钮。** 一个「进入」按钮既不多收集任何信息，
   > 也不改变任何行为，纯粹是多一步。
2. **「我的」页一键完善** —— 选头像 + 昵称（预填），保存后生效
3. 头像需要**上传**（`chooseAvatar` 给的是手机本地临时路径）→ `POST /users/avatar`

## 7. 新页面检查清单

- [ ] 用 `app.wxss` 的通用类，不自己写圆角/阴影/颜色
- [ ] 左右留白 24rpx
- [ ] **按钮高度只用 `min-height`，不要写死 `height` + 固定 `line-height`** ——
      标签一旦换行（系统字号调大 / 屏幕窄 / 文案变长），第二行会溢出按钮盒子，
      压到下面那个按钮上。同一份代码在"有的手机上"看起来两个按钮叠在一起，就是这个
- [ ] **竖排的两个按钮用 `.btn-stack` 包起来**，不要靠 `.btn + .btn` 相邻选择器 ——
      中间多包一层 view 就失效了
- [ ] 有头像的地方用 `avatar.avatarOf` 兜底
- [ ] **头像 URL 过 `utils/url.js` 的 `absolute()`** —— 兜底用。
      服务端现在给的是**绝对地址**（库里存相对路径，出口时按请求 Host 拼），
      `absolute()` 对绝对地址是幂等的，所以调了不会错、不调也不会坏
- [ ] **`<image>` 必须挂 `binderror`** —— 加载失败要退回渐变首字母头像，
      不能让用户看一个空白圆（也就看不出到底是"没头像"还是"坏了"）
- [ ] 改了代码要改 `config.js` 的 `APP_VERSION` / `BUILD_TIME`（「我的」页底部会显示，
      用来确认手机上跑的是不是新包）
- [ ] **单行输入框**用 `.input`（已固定 88rpx 高）；**多行**再加 `.textarea`
- [ ] 卡片里竖排的两个按钮不用自己加间距（`.card > .btn + .btn` 已统一）
- [ ] 空态有 emoji + 标题 + 解释 + 按钮
- [ ] 按钮有按压反馈
- [ ] 文案是给用户看的
- [ ] `node miniprogram/test/index.js` 通过
