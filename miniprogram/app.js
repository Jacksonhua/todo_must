const auth = require('./utils/auth.js')

App({
  globalData: {
    userInfo: null
  },

  onLaunch: function () {
    // 没有登录态就直接去登录页
    if (!auth.isLoggedIn()) {
      wx.reLaunch({ url: '/pages/login/login' })
    }
  }
})
