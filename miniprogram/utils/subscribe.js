const config = require('../config.js')

/**
 * 在**用户点击里**申请订阅授权，返回用户是否授权。
 *
 * <p>只有一个模板：一次授权 = 一条消息，日常提醒和断卡通知共用这个池子。
 *
 * <p>微信规定 `wx.requestSubscribeMessage` 只能由点击触发，所以这个函数必须
 * 在点击回调里同步调用，不能放在请求的 then 里 —— 那时候已经不是「用户手势」了。
 *
 * <p>没配模板 id（本地开发）时立刻 resolve(false)：不弹空窗，业务照常走。
 *
 * @returns {Promise<boolean>}
 */
function request() {
  const id = config.SUBSCRIBE_TEMPLATE_ID
  if (!id) {
    return Promise.resolve(false)
  }

  return new Promise(function (resolve) {
    wx.requestSubscribeMessage({
      tmplIds: [id],
      // 用 complete 而不是 success/fail：用户拒绝、系统错误都只意味着「没有授权」，
      // 不该让业务流程卡住
      complete: function (res) {
        resolve(!!(res && res[id] === 'accept'))
      }
    })
  })
}

module.exports = {
  request: request
}
