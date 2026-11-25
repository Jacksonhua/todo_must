const session = require('./utils/session.js')

App({
  globalData: {
    userInfo: null
  },

  /**
   * 没有登录页 —— 一打开就在后台把登录做完，首页直接显示。
   *
   * <p>这里只是"提前开始"，不阻塞任何人：请求层会 await 同一个
   * `ensureLogin()` Promise，所以页面不用关心登录完成没有。
   */
  onLaunch: function () {
    session.ensureLogin().catch(function (err) {
      // 不吞异常只是在这里没地方抛：真正的失败会由页面那次请求抛给调用方，
      // 用户看到的是"网络好像不太通" + 重试入口
      console.error('自动登录失败', err && err.message)
    })
  }
})
