// 应用配置。
//
// 后端地址：本地开发指向本机；上线前换成正式域名，并且**必须**在小程序后台
// 「开发 - 开发管理 - 服务器域名」里配成 request 合法域名，且必须是 HTTPS。
const BASE_URL = 'http://127.0.0.1:8080'

// 微信订阅消息模板 id：必须与小程序后台申请到的模板完全一致（字段名也要一致）。
// 放在服务端配置里，前端只在必要时透传给微信弹窗参数。
const SUBSCRIBE_TEMPLATE_ID = ''

module.exports = {
  BASE_URL: BASE_URL,
  SUBSCRIBE_TEMPLATE_ID: SUBSCRIBE_TEMPLATE_ID
}
