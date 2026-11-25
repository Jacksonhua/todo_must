const request = require('../../utils/request.js')
const auth = require('../../utils/auth.js')

Page({
  data: {
    submitting: false,
    // 登录失败过一次：不再自动重试，改成给一个「进入」按钮
    failed: false,
    // 从「退出登录」过来的：停在首页，等用户自己点进入
    manual: false
  },

  /**
   * 打开就自动登录，不让人先点一下「进入」。
   *
   * <p>唯一的例外是 {@code manual=1} —— 那是「我的」页退出登录后回来的场景，
   * 自动登录会把人当场登回去，退出就白点了。
   *
   * @returns {Promise} 测试要等它，页面生命周期里不关心
   */
  onLoad: function (query) {
    var manual = !!(query && query.manual)
    this.setData({ manual: manual })

    if (auth.isLoggedIn()) {
      wx.switchTab({ url: '/pages/index/index' })
      return Promise.resolve()
    }
    if (manual) {
      return Promise.resolve()
    }
    return this.autoEnter()
  },

  onShow: function () {
    // 已经登录了就直接回首页（比如从别的页面退回来）
    if (auth.isLoggedIn()) {
      wx.switchTab({ url: '/pages/index/index' })
    }
  },

  /**
   * 自动进入：正在登录就不重复发；失败过就停下来等用户点。
   *
   * <p>失败**不自动重试** —— 网络断了会变成死循环刷接口。
   */
  autoEnter: function () {
    if (this.data.submitting || this.data.failed) {
      return Promise.resolve()
    }
    return this.onSubmit()
  },

  onSubmit: function () {
    var self = this
    if (this.data.submitting) {
      return Promise.resolve()
    }
    this.setData({ submitting: true, failed: false })

    // 零输入：拿到 code 就登录，昵称默认「微信用户」，
    // 真昵称头像去「我的」页一键设置。
    return new Promise(function (resolve) {
      wx.login({
        success: function (loginRes) {
          if (!loginRes.code) {
            // 拿不到 code 基本只有一个原因：AppID 没配（游客模式下 wx.login 不可用）
            self.fail('拿不到登录凭证，请检查 AppID 配置')
            resolve()
            return
          }
          request
            .post('/api/v1/auth/login', { code: loginRes.code })
            .then(function (data) {
              auth.save(data.token)
              // 登录前是从分享链接进来的？登录完回到那个邀请码
              var pending = wx.getStorageSync('pendingInviteCode')
              if (pending) {
                wx.removeStorageSync('pendingInviteCode')
                wx.reLaunch({ url: '/pages/accept/accept?code=' + pending })
                return
              }
              wx.switchTab({ url: '/pages/index/index' })
            })
            .catch(function () {
              self.fail('没进去，再试一次')
            })
            .then(resolve, resolve)
        },
        fail: function () {
          self.fail('登录失败，请检查 AppID 配置')
          resolve()
        }
      })
    })
  },

  fail: function (message) {
    this.setData({ submitting: false, failed: true })
    wx.showToast({ title: message, icon: 'none' })
  }
})
