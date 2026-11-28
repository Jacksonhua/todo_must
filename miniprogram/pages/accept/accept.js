const request = require('../../utils/request.js')
const config = require('../../config.js')
const avatar = require('../../utils/avatar.js')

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

    // 没登录也不用跳走 —— 请求层会先自动登录，再把这个请求发出去
    return this.load()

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

    var daily = config.SUBSCRIBE_TEMPLATE_DAILY_ID
    var brk = config.SUBSCRIBE_TEMPLATE_BREAK_ID
    var ids = []
    if (daily) {
      ids.push(daily)
    }
    if (brk) {
      ids.push(brk)
    }
    if (ids.length === 0) {
      // 没配模板 id（本地开发）：跳过订阅弹窗，直接建立关系
      this.doAccept(false, false)
      return
    }

    var self = this
    wx.requestSubscribeMessage({
      tmplIds: ids,
      complete: function (res) {
        // 两个模板分开判断：用户可能只勾了日常，没勾断卡
        self.doAccept(daily && res[daily] === 'accept', brk && res[brk] === 'accept')
      }
    })
  },

  doAccept: function (grantedDaily, grantedBreak) {
    var self = this
    request
      .post('/api/v1/invitations/' + this.data.code + '/accept', {
        grantedDaily: !!grantedDaily,
        grantedBreak: !!grantedBreak
      })
      .then(function () {
        wx.removeStorageSync(PENDING_KEY)
        wx.showToast({
          title: grantedDaily || grantedBreak ? '好，开始互相监督' : '关系已建立',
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
