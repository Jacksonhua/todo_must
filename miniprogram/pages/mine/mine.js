const request = require('../../utils/request.js')
const auth = require('../../utils/auth.js')
const avatar = require('../../utils/avatar.js')
const uploader = require('../../utils/upload.js')
const url = require('../../utils/url.js')
const config = require('../../config.js')

Page({
  data: {
    loading: true,
    nickname: '',
    // avatarUrl 是可直接塞进 <image src> 的地址（服务端已经给绝对地址，
    // url.absolute() 只是兜底：老版本后端给的是相对路径）
    avatarUrl: '',
    avatarPath: '',
    avatarInitial: '',
    avatarBg: '',
    // 显示在页面底部，用来确认手机上跑的是不是最新包
    appVersion: config.APP_VERSION,
    buildTime: config.BUILD_TIME,
    asSupervised: [],
    asSupervisor: [],
    // 设置资料用的临时值
    draftNickname: '',
    draftAvatarPath: '',
    draftAvatarUrl: '',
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
          avatarUrl: url.absolute(me.avatarUrl),
          avatarPath: me.avatarUrl || '',
          avatarInitial: face.initial,
          avatarBg: face.background,
          draftNickname: me.nickname,
          draftAvatarPath: me.avatarUrl || '',
          draftAvatarUrl: url.absolute(me.avatarUrl),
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
    this.setData({
      editing: false,
      draftNickname: this.data.nickname,
      draftAvatarPath: this.data.avatarPath,
      draftAvatarUrl: this.data.avatarUrl
    })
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
      .then(function (uploadedPath) {
        self.setData({
          draftAvatarPath: uploadedPath,
          draftAvatarUrl: url.absolute(uploadedPath)
        })
      })
      .catch(function () {})
  },

  /**
   * 头像加载失败。
   *
   * <p>不处理的话 `<image>` 会留一个**空白圆**，看起来像"头像功能坏了"，
   * 而且一点线索都没有。这里退回首字母头像，并把失败的地址打到 vConsole ——
   * 一眼能看出是"路径是相对的"（/uploads/...，小程序当成包内文件，压根不联网）
   * 还是"真的加载不到"（http://... 但请求失败）。
   */
  onAvatarError: function (e) {
    console.warn('头像加载失败', e.detail && e.detail.errMsg)
    this.setData({ avatarUrl: '' })
  },

  onDraftAvatarError: function (e) {
    console.warn('头像预览失败', e.detail && e.detail.errMsg)
    this.setData({ draftAvatarUrl: '' })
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
        avatarUrl: this.data.draftAvatarPath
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
    // manual=1：登录页不再自动登录，否则刚退出就被当场登回去
    wx.reLaunch({ url: '/pages/login/login?manual=1' })
  }
})
