// 统一请求封装。
//
// 红线：页面里**禁止**直接 wx.request —— 统一走这里，才能保证
//   - 没有登录态时先自动登录（没有登录页，用户不该看到"未登录"）
//   - token 自动注入
//   - 令牌失效自动重登并重试一次
//   - 错误码统一翻译成面向用户的文案
const config = require('../config.js')
const auth = require('./auth.js')
const errors = require('./errors.js')

function buildHeader(needAuth) {
  const header = { 'content-type': 'application/json' }
  if (needAuth) {
    const token = auth.get()
    if (token) {
      header.Authorization = 'Bearer ' + token
    }
  }
  return header
}

/**
 * 真正发请求。**不**做登录态处理 —— 那是 request() 的事。
 */
function send(options) {
  const method = options.method || 'GET'
  const needAuth = options.auth !== false
  const silent = options.silent === true

  return new Promise(function (resolve, reject) {
    wx.request({
      url: config.BASE_URL + options.url,
      method: method,
      data: options.data,
      header: buildHeader(needAuth),
      success: function (res) {
        const body = res.data || {}

        if (body.code === 0) {
          resolve(body.data)
          return
        }
        // 40405 = 令牌里的用户已经不存在（重置过开发库）。
        // 现在 JWT 过滤器会先查一次用户、直接回 40101；这里保留 40405 作为兜底
        // （/auth/me 走的是 Service 层判断）。两种情况都按「登录态失效」重登再重放，
        // 否则旧令牌会让页面一直空白。
        if (body.code === 40101 || body.code === 40405) {
          handleUnauthorized(options, resolve, reject)
          return
        }
        if (!silent) {
          wx.showToast({ title: errors.messageOf(body.code), icon: 'none' })
        }
        reject(body)
      },
      fail: function (err) {
        if (!silent) {
          wx.showToast({ title: '网络好像不太通', icon: 'none' })
        }
        reject(err)
      }
    })
  })
}

/**
 * 令牌失效：重新登录一次，然后把原请求重放一遍。
 *
 * <p>用户不该看到"登录已过期，重新进一下"这种话 —— 重新进一次我们也只是重新登录。
 * 只重试一次，避免死循环。
 */
function handleUnauthorized(options, resolve, reject) {
  const session = require('./session.js')
  session.reset()

  if (options.retried) {
    reject({ code: 40101, message: '登录失败' })
    return
  }

  session
    .ensureLogin()
    .then(function () {
      return send(Object.assign({}, options, { retried: true }))
    })
    .then(resolve, reject)
}

/**
 * 发一个请求。
 *
 * @param {Object} options
 * @param {string} options.url     以 /api/v1 开头的路径
 * @param {string} [options.method]
 * @param {Object} [options.data]
 * @param {boolean} [options.auth]  默认需要登录态
 * @param {boolean} [options.silent]  true 时不弹错误提示，由调用方自己处理
 * @returns {Promise} 成功时 resolve 业务 data，失败时 reject { code, message }
 */
function request(options) {
  if (options.auth === false) {
    return send(options)
  }
  // 已经有令牌就**同步**发出去 —— 多包一层 then 会让所有调用方都晚一个微任务，
  // 不只是测试，页面里"点一下立刻置 loading"这种顺序也会变。
  if (auth.isLoggedIn()) {
    return send(options)
  }
  // 没有登录页，所以这里必须先把登录做完再发 —— 并发的请求共用同一次登录
  const session = require('./session.js')
  return session.ensureLogin().then(function () {
    return send(options)
  })
}

module.exports = {
  get: function (url, data, options) {
    return request(Object.assign({ url: url, method: 'GET', data: data }, options || {}))
  },
  post: function (url, data, options) {
    return request(Object.assign({ url: url, method: 'POST', data: data }, options || {}))
  },
  put: function (url, data, options) {
    return request(Object.assign({ url: url, method: 'PUT', data: data }, options || {}))
  },
  patch: function (url, data, options) {
    return request(Object.assign({ url: url, method: 'PATCH', data: data }, options || {}))
  },
  del: function (url, data, options) {
    return request(Object.assign({ url: url, method: 'DELETE', data: data }, options || {}))
  }
}
