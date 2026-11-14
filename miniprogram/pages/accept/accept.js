const request = require('../../utils/request.js')
const auth = require('../../utils/auth.js')
const config = require('../../config.js')
const avatar = require('../../utils/avatar.js')

// 邀请码暂存键：没登录时先存着，登录完再回来
const PENDING_KEY = 'pendingInviteCode'

Page({
  data: {
    code: '',
    nickname: '',
    goalTitle: '',
    expiresAt: '',
    avatarInitial: '',
    loading: true,
    accepting: false
  },

  onLoad: function (query) {
    var code = (query && query.code) || ''
    this.setData({ code: code })

    if (!code) {
      this.setData({ loading: false })
      wx.showToast({ title: '邀请码丢了', icon: 'none' })
      return
    }

    // 分享链接打开时可能还没登录：先把邀请码存下来，登录完自动回来
    if (!auth.isLoggedIn()) {
      wx.setStorageSync(PENDING_KEY, code)
      wx.reLaunch({ url: '/pages/login/login' })
      return
    }

    this.load()
  },

  load: function () {
    var self = this
    return request
      .get('/api/v1/invitations/' + this.data.code)
      .then(function (data) {
        var face = avatar.avatarOf(data.nickname, data.supervisedId)
        self.setData({
          loading: false,
          nickname: data.nickname,
          goalTitle: data.goalTitle,
          expiresAt: data.expiresAt,
          avatarInitial: face.initial
        })
      })
      .catch(function () {
        self.setData({ loading: false })
      })
  },

  /**
   * 接受邀请。
   *
   * <p>关键：**授权和接受在同一次点击里完成**。微信规定订阅弹窗只能由用户点击触发，
   * 如果拆成"先接受、再授权"两步，用户会觉得被要求操作了两次，而且第二步很容易被忘掉。
   */
  onAccept: function () {
    if (this.data.accepting) {
      return
    }
    this.setData({ accepting: true })

    if (!config.SUBSCRIBE_TEMPLATE_ID) {
      // 没配模板 id（本地开发）：跳过订阅弹窗，直接建立关系
      this.doAccept(false)
      return
    }

    var self = this
    wx.requestSubscribeMessage({
      tmplIds: [config.SUBSCRIBE_TEMPLATE_ID],
      complete: function (res) {
        var granted = res[config.SUBSCRIBE_TEMPLATE_ID] === 'accept'
        self.doAccept(granted)
      }
    })
  },

  doAccept: function (granted) {
    var self = this
    request
      .post('/api/v1/invitations/' + this.data.code + '/accept', { granted: granted })
      .then(function () {
        wx.removeStorageSync(PENDING_KEY)
        wx.showToast({ title: granted ? '好，开始互相监督' : '关系已建立', icon: 'success' })
        setTimeout(function () {
          wx.switchTab({ url: '/pages/index/index' })
        }, 1200)
      })
      .catch(function () {
        self.setData({ accepting: false })
      })
  }
})
