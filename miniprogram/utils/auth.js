// 登录态。
//
// token 只存 storage，**禁止** console.log 出来（会进开发者工具的日志面板，
// 上传抓包也容易带出去）。
const TOKEN_KEY = 'token'

function save(token) {
  wx.setStorageSync(TOKEN_KEY, token)
}

function get() {
  return wx.getStorageSync(TOKEN_KEY) || ''
}

function clear() {
  wx.removeStorageSync(TOKEN_KEY)
}

function isLoggedIn() {
  return !!get()
}

module.exports = {
  save: save,
  get: get,
  clear: clear,
  isLoggedIn: isLoggedIn
}
