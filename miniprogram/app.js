const badge = require('./utils/badge.js')

// 不在启动时静默登录。
//
// 首页需要明确显示「微信一键登录」入口：用户点了才 wx.login。
// 其他页面（接受邀请等）仍由 utils/request.js 在发请求前自动补登录，
// 所以分享链接打开后不会卡住。
App({
  globalData: {
    userInfo: null
  },

  onShow: function () {
    // 回到前台刷新一次角标：待处理 + 对方回应。
    // 没登录时 badge.refresh 自己会跳过，不会触发静默登录。
    badge.refresh()
  }
})
