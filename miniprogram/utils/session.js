// 自动登录。
//
// 没有登录页 —— 打开小程序直接就是首页。所以「拿 token」这件事必须在**任何请求之前**
// 自动完成，而且并发的请求只能触发一次 wx.login（code 是一次性的，打两次就废一次）。
//
// 约定：页面**永远不调用**这里。所有请求都走 utils/request.js，它在发请求前会 await
// ensureLogin()，页面不用关心"登录完了没有"。
const auth = require('./auth.js')

// 正在登录的那一次。并发调用方共用同一个 Promise。
let inflight = null

function login() {
  // 懒加载：request.js 也要用 ensureLogin，两个文件顶部互相 require
  // 会拿到半初始化的模块
  const request = require('./request.js')

  return new Promise(function (resolve, reject) {
    wx.login({
      success: function (res) {
        // 拿不到 code 基本只有一个原因：AppID 没配（游客模式下 wx.login 不可用）
        if (!res.code) {
          reject(new Error('拿不到登录凭证'))
          return
        }
        request
          .post('/api/v1/auth/login', { code: res.code }, { auth: false })
          .then(function (data) {
            auth.save(data.token)
            resolve(data.token)
          })
          .catch(reject)
      },
      fail: reject
    })
  })
}

/**
 * 保证有 token。已有登录态立刻返回；没有就登录一次。
 *
 * <p>失败**不缓存** —— 下次请求会重新试，用户点了别的按钮就能恢复。
 */
function ensureLogin() {
  if (auth.isLoggedIn()) {
    return Promise.resolve(auth.get())
  }
  if (!inflight) {
    inflight = login().then(
      function (token) {
        inflight = null
        return token
      },
      function (err) {
        inflight = null
        throw err
      }
    )
  }
  return inflight
}

/**
 * 丢掉登录态。令牌失效时由请求层调用。
 *
 * <p>没有「退出登录」这个功能：微信小程序的身份就是 openid，
 * 退出之后 `wx.login` 还是同一个人，那个按钮只会骗人。
 */
function reset() {
  auth.clear()
  inflight = null
}

module.exports = {
  ensureLogin: ensureLogin,
  reset: reset
}
