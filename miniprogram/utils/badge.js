// 收件箱 tab 的角标。
//
// 角标 = 我作为监督者「待处理」的 + 我作为被监督者「对方回应未读」的。
// **不是按未读算**：看过了但没确认，仍然是有事没做完。
const request = require('./request.js')
const auth = require('./auth.js')

const TAB_INDEX = 1

function set(count) {
  var n = count || 0
  if (n > 0) {
    wx.setTabBarBadge({ index: TAB_INDEX, text: n > 99 ? '99+' : String(n) })
  } else {
    wx.removeTabBarBadge({ index: TAB_INDEX })
  }
}

/**
 * 从服务端拉一次角标数。
 *
 * <p>没登录时直接清零、**不发请求** —— 首页要保留显式的「微信一键登录」，
 * 不能因为刷角标把用户静默登录了。
 */
function refresh() {
  if (!auth.isLoggedIn()) {
    set(0)
    return Promise.resolve()
  }
  return request
    .get('/api/v1/events/badge', null, { silent: true })
    .then(function (data) {
      set((data.pendingCount || 0) + (data.feedbackUnreadCount || 0))
    })
    .catch(function () {})
}

module.exports = {
  set: set,
  refresh: refresh
}
