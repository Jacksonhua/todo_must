// 统一请求封装。
//
// 红线：页面里**禁止**直接 wx.request —— 统一走这里，才能保证
//   - token 自动注入
//   - 401 自动回登录页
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
        if (body.code === 40101) {
          // 令牌失效：清掉登录态回登录页，不弹提示（马上要跳走了）
          auth.clear()
          wx.reLaunch({ url: '/pages/login/login' })
          reject(body)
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
  del: function (url, data, options) {
    return request(Object.assign({ url: url, method: 'DELETE', data: data }, options || {}))
  }
}
