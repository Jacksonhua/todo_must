const request = require('../../utils/request.js')
const subscribe = require('../../utils/subscribe.js')
const avatar = require('../../utils/avatar.js')
const errors = require('../../utils/errors.js')

Page({
  data: {
    code: '',
    nickname: '',
    goalTitle: '',
    expiresAt: '',
    avatarInitial: '',
    loading: true,
    accepting: false,
    errorText: ''
  },

  onLoad: function (query) {
    var code = (query && query.code) || ''
    this.setData({ code: code })

    if (!code) {
      this.setData({ loading: false, errorText: '邀请码丢了' })
      return
    }

    // 没登录也不用跳走 —— 请求层会先自动登录，再把这个请求发出去
    return this.load()
  },

  load: function () {
    var self = this
    // 错误在页面里展示，不再额外弹 toast：邀请码过期/已结束需要停在这一页看说明
    return request
      .get('/api/v1/invitations/' + this.data.code, null, { silent: true })
      .then(function (data) {
        // 已经接受过、关系还在：别让他停在「接受」按钮上，直接回首页
        if (data.joined) {
          wx.showToast({ title: '你们已经在互相监督了', icon: 'none' })
          wx.switchTab({ url: '/pages/index/index' })
          return
        }
        var face = avatar.avatarOf(data.nickname, data.supervisedId)
        self.setData({
          loading: false,
          nickname: data.nickname,
          goalTitle: data.goalTitle,
          expiresAt: data.expiresAt,
          avatarInitial: face.initial
        })
      })
      .catch(function (err) {
        self.setData({
          loading: false,
          errorText: err && err.code ? errors.messageOf(err.code) : '网络好像不太通'
        })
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

    var self = this
    // 没配模板 id（本地开发）时 request() 立刻返回 false，不弹空窗
    subscribe.request().then(function (granted) {
      self.doAccept(granted)
    })
  },

  doAccept: function (grantedDaily) {
    var self = this
    request
      .post('/api/v1/invitations/' + this.data.code + '/accept', {
        grantedDaily: !!grantedDaily
      })
      .then(function () {
        wx.showToast({
          title: grantedDaily ? '好，开始互相监督' : '关系已建立',
          icon: 'success'
        })
        setTimeout(function () {
          wx.switchTab({ url: '/pages/index/index' })
        }, 1200)
      })
      .catch(function () {
        self.setData({ accepting: false })
      })
  }
})
