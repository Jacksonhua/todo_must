// 不在启动时静默登录。
//
// 首页需要明确显示「微信一键登录」入口：用户点了才 wx.login。
// 其他页面（接受邀请等）仍由 utils/request.js 在发请求前自动补登录，
// 所以分享链接打开后不会卡住。
App({
  globalData: {
    userInfo: null
  }
})
