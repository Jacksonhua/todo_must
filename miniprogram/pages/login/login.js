const request = require('../../utils/request.js')
const auth = require('../../utils/auth.js')

Page({
  data: {
    nickname: '',
    submitting: false
  },

  onShow: function () {
    // 已经登录了就直接回首页
    if (auth.isLoggedIn()) {
      wx.switchTab({ url: '/pages/index/index' })
    }
  },

  onNicknameInput: function (e) {
    this.setData({ nickname: e.detail.value })
  },

  onSubmit: function () {
    if (this.data.submitting) {
      return
    }
    this.setData({ submitting: true })

    wx.login({
      success: function (loginRes) {
        if (!loginRes.code) {
          // 拿不到 code 基本只有一个原因：AppID 没配（游客模式下 wx.login 不可用）
          this.setData({ submitting: false })
          wx.showToast({ title: '拿不到登录凭证，请检查 AppID 配置', icon: 'none' })
          return
        }
        request
          .post('/api/v1/auth/login', {
            code: loginRes.code,
            nickname: this.data.nickname.trim()
          })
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
            this.setData({ submitting: false })
          }.bind(this))
      }.bind(this),
      fail: function () {
        this.setData({ submitting: false })
        wx.showToast({ title: '登录失败，请检查 AppID 配置', icon: 'none' })
      }
    })
  }
})
