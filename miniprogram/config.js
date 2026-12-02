// 应用配置。
//
// ── 后端地址 ───────────────────────────────────────────────────────────────
// 现在指向**正式域名**（HTTPS），上传体验版 / 提审都用它。
//
// 本地联调想连自己电脑时，临时改成 http://127.0.0.1:8080（模拟器）或
// http://192.168.1.4:8080（真机，手机和电脑同一个 Wi-Fi），改完记得改回来 ——
// 提交前一定确认这里是正式域名，否则体验版一点开就是「网络不太通」。
//
// 正式域名必须同时配进小程序后台
// 「开发 - 开发管理 - 开发设置 - 服务器域名」：request / uploadFile / downloadFile
// 三个都要加（头像上传走 uploadFile，头像展示走 downloadFile），且必须已备案、443 端口。
const BASE_URL = 'https://wx.whhlovexmy.cn'

// ── 版本戳 ────────────────────────────────────────────────────────────────
// 每次改完代码、上传体验版之前，把这两个值改掉。
// 「我的」页底部会显示它 —— 手机上显示的版本对不上，就说明跑的还是旧包，
// 不用猜"到底是代码没改对，还是包没更新"。
const APP_VERSION = '1.9.0'
const BUILD_TIME = '2026-12-02 10:00'

// ── 目标留言轮询 ──────────────────────────────────────────────────────────
// 只在目标详情页可见时运行；对方的新留言最多等这么久就会出现。
// 连续失败时按 2 倍退避，封顶 MAX（不要让断网时越退越久，恢复后要立刻回到基准）。
const NOTE_POLL_INTERVAL_MS = 3000
const NOTE_POLL_MAX_INTERVAL_MS = 12000

// ── 微信订阅消息模板 id ────────────────────────────────────────────────────
// 只有一个模板（微信后台的「服务状态提醒」），日常提醒和断卡通知共用。
// 原因：一次性订阅是「用户 + 模板」维度，一次授权只能发一条 ——
// 两个模板 id 填同一个也还是一份授权，后端却会多记一次额度（ADR-0010）。
// 留空时前端会跳过订阅弹窗、直接走业务流程（本地开发方便，但没有微信推送）。
// 必须与后端 app.wechat.templates.daily.template-id 一致。
const SUBSCRIBE_TEMPLATE_ID = 'OLErjQ3NN9BBoUgEOBkk1867zwZmP-ncE64Akhex924'

module.exports = {
  BASE_URL: BASE_URL,
  APP_VERSION: APP_VERSION,
  BUILD_TIME: BUILD_TIME,
  SUBSCRIBE_TEMPLATE_ID: SUBSCRIBE_TEMPLATE_ID,
  NOTE_POLL_INTERVAL_MS: NOTE_POLL_INTERVAL_MS,
  NOTE_POLL_MAX_INTERVAL_MS: NOTE_POLL_MAX_INTERVAL_MS
}
