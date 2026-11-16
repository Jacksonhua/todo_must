const request = require('../../utils/request.js')
const auth = require('../../utils/auth.js')
const avatar = require('../../utils/avatar.js')
const uploader = require('../../utils/upload.js')

Page({
  data: {
    loading: true,
    nickname: '',
    avatarUrl: '',
    avatarInitial: '',
    avatarBg: '',
    asSupervised: [],
    asSupervisor: [],
    // 设置资料用的临时值
    draftNickname: '',
    draftAvatar: '',
    editing: false,
    saving: false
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
          draftNickname: me.nickname,
          draftAvatar: me.avatarUrl,
          asSupervised: relations.asSupervised || [],
          asSupervisor: relations.asSupervisor || []
        })
      })
      .catch(function () {
        self.setData({ loading: false })
      })
  },

  // ---------- 设置资料 ----------

  onEdit: function () {
    this.setData({ editing: true })
  },

  onCancel: function () {
    this.setData({ editing: false, draftNickname: this.data.nickname, draftAvatar: this.data.avatarUrl })
  },

  /**
   * 选头像。微信的 chooseAvatar 给的是**手机本地临时路径**，必须上传才能存。
   */
  onChooseAvatar: function (e) {
    var self = this
    var tempPath = e.detail.avatarUrl
    if (!tempPath) {
      return
    }
    uploader
      .upload(tempPath, 'file')
      .then(function (uploadedUrl) {
        self.setData({ draftAvatar: uploadedUrl })
      })
      .catch(function () {})
  },

  /**
   * 昵称输入框。type="nickname" 会**预填**微信昵称，用户不用打字。
   */
  onNicknameInput: function (e) {
    this.setData({ draftNickname: e.detail.value })
  },

  onSave: function () {
    var self = this
    if (this.data.saving) {
      return
    }
    this.setData({ saving: true })

    request
      .post('/api/v1/users/profile', {
        nickname: this.data.draftNickname.trim(),
        avatarUrl: this.data.draftAvatar
      })
      .then(function () {
        self.setData({ saving: false, editing: false })
        wx.showToast({ title: '好了', icon: 'success' })
        self.load()
      })
      .catch(function () {
        self.setData({ saving: false })
      })
  },

  // ---------- 关系 ----------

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
