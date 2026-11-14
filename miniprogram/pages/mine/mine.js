const request = require('../../utils/request.js')
const auth = require('../../utils/auth.js')
const avatar = require('../../utils/avatar.js')

Page({
  data: {
    loading: true,
    nickname: '',
    avatarUrl: '',
    avatarInitial: '',
    avatarBg: '',
    asSupervised: [],
    asSupervisor: []
  },

  onShow: function () {
    this.load()
  },

  load: function () {
    var self = this
    return Promise.all([request.get('/api/v1/auth/me'), request.get('/api/v1/me/relations')])
      .then(function (results) {
        var me = results[0]
        var relations = results[1]
        var face = avatar.avatarOf(me.nickname, me.userId)
        self.setData({
          loading: false,
          nickname: me.nickname,
          avatarUrl: me.avatarUrl,
          avatarInitial: face.initial,
          avatarBg: face.background,
          asSupervised: relations.asSupervised || [],
          asSupervisor: relations.asSupervisor || []
        })
      })
      .catch(function () {
        self.setData({ loading: false })
      })
  },

  onDissolve: function (e) {
    var supervisedId = e.currentTarget.dataset.supervised
    var supervisorId = e.currentTarget.dataset.supervisor
    var self = this
    wx.showModal({
      title: '结束这段关系？',
      content: '结束之后提醒就停了。打卡记录会留着。',
      confirmText: '结束',
      confirmColor: '#e5484d',
      success: function (res) {
        if (!res.confirm) {
          return
        }
        request.del('/api/v1/relations/' + supervisedId + '/' + supervisorId).then(function () {
          wx.showToast({ title: '已结束', icon: 'success' })
          self.load()
        })
      }
    })
  },

  onInvite: function () {
    wx.navigateTo({ url: '/pages/invite/invite' })
  },

  onLogout: function () {
    auth.clear()
    wx.reLaunch({ url: '/pages/login/login' })
  }
})
