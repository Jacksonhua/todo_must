// 应用配置。
//
// ── 后端地址 ───────────────────────────────────────────────────────────────
// 开发时用 http://127.0.0.1:8080（微信开发者工具的模拟器能访问）。
//
// 真机调试要改成**电脑的局域网 IP**（手机访问不到 127.0.0.1）：
//     const BASE_URL = 'http://192.168.1.4:8080'
// 查自己的 IP：PowerShell 里执行 `ipconfig`，看"IPv4 地址"。
// 后端默认监听所有网卡，所以不用改后端配置；手机和电脑要在同一个 Wi-Fi 下。
//
// 上线必须换成正式域名 + HTTPS，并且在小程序后台
// 「开发 - 开发管理 - 服务器域名」里配成 request 合法域名。
const BASE_URL = 'http://192.168.1.4:8080'

// ── 版本戳 ────────────────────────────────────────────────────────────────
// 每次改完代码、上传体验版之前，把这两个值改掉。
// 「我的」页底部会显示它 —— 手机上显示的版本对不上，就说明跑的还是旧包，
// 不用猜"到底是代码没改对，还是包没更新"。
const APP_VERSION = '1.6.2'
const BUILD_TIME = '2026-11-28 00:52'

// ── 目标留言轮询 ──────────────────────────────────────────────────────────
// 只在目标详情页可见时运行；对方的新留言最多等这么久就会出现。
// 连续失败时按 2 倍退避，封顶 MAX（不要让断网时越退越久，恢复后要立刻回到基准）。
const NOTE_POLL_INTERVAL_MS = 3000
const NOTE_POLL_MAX_INTERVAL_MS = 12000

// ── 微信订阅消息模板 id ────────────────────────────────────────────────────
// 必须与小程序后台申请到的模板**完全一致**（包括后端 app.wechat.templates.daily / .break）。
// 留空时前端会跳过订阅弹窗、直接建立关系（本地开发方便，但没有微信推送）。
//
// 两个模板、两个额度池，互不相通：
//   daily：邀请被接受、21:00 提醒、完成、推迟
//   break：断卡专用，只在关系断掉时用，不会被日常推送吃掉
const SUBSCRIBE_TEMPLATE_DAILY_ID = ''
const SUBSCRIBE_TEMPLATE_BREAK_ID = ''

module.exports = {
  BASE_URL: BASE_URL,
  APP_VERSION: APP_VERSION,
  BUILD_TIME: BUILD_TIME,
  SUBSCRIBE_TEMPLATE_DAILY_ID: SUBSCRIBE_TEMPLATE_DAILY_ID,
  SUBSCRIBE_TEMPLATE_BREAK_ID: SUBSCRIBE_TEMPLATE_BREAK_ID,
  NOTE_POLL_INTERVAL_MS: NOTE_POLL_INTERVAL_MS,
  NOTE_POLL_MAX_INTERVAL_MS: NOTE_POLL_MAX_INTERVAL_MS
}
