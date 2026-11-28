const config = require('../config.js')

/**
 * 在**用户点击里**申请订阅授权，返回 `{ daily, break }`。
 *
 * <p>微信规定 `wx.requestSubscribeMessage` 只能由点击触发，所以这个函数必须
 * 在点击回调里同步调用，不能放在请求的 then 里 —— 那时候已经不是「用户手势」了。
 *
 * <p>没配模板 id（本地开发）时立刻 resolve 两个 false：不弹空窗，业务照常走。
 *
 * @param {string[]} wanted 要申请的模板代号，如 ['daily'] 或 ['daily', 'break']
 * @returns {Promise<{daily: boolean, break: boolean}>}
 */
function request(wanted) {
  const dailyId = wanted.indexOf('daily') >= 0 ? config.SUBSCRIBE_TEMPLATE_DAILY_ID : ''
  const breakId = wanted.indexOf('break') >= 0 ? config.SUBSCRIBE_TEMPLATE_BREAK_ID : ''

  const ids = []
  if (dailyId) {
    ids.push(dailyId)
  }
  if (breakId) {
    ids.push(breakId)
  }
  if (ids.length === 0) {
    return Promise.resolve({ daily: false, break: false })
  }

  return new Promise(function (resolve) {
    wx.requestSubscribeMessage({
      tmplIds: ids,
      // 用 complete 而不是 success/fail：用户拒绝、系统错误都只意味着「没有授权」，
      // 不该让业务流程卡住
      complete: function (res) {
        const result = res || {}
        resolve({
          daily: !!(dailyId && result[dailyId] === 'accept'),
          break: !!(breakId && result[breakId] === 'accept')
        })
      }
    })
  })
}

module.exports = {
  request: request
}
