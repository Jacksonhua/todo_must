const request = require('../../utils/request.js')
const format = require('../../utils/format.js')
const avatar = require('../../utils/avatar.js')
const url = require('../../utils/url.js')
const auth = require('../../utils/auth.js')
const session = require('../../utils/session.js')
const uploader = require('../../utils/upload.js')
const view = require('./view.js')
const badge = require('../../utils/badge.js')

const DEFAULT_NICKNAME = '微信用户'
const PROFILE_SKIP_PREFIX = 'profile_skipped_'

Page({
  data: {
    loading: true,
    failed: false,
    // 没有 token 时显示「微信一键登录」，而不是让用户看一屏空白
    needLogin: false,
    loginFailed: false,
    loggingIn: false,
    isEmpty: false,
    todayLabel: '',
    greeting: '',
    heroText: '找个搭子，做个约定',
    asSupervised: [],
    asSupervisor: [],
    // 已经断卡的关系：只读卡片 + 重新邀请入口
    broken: [],
    // 登录后自动弹出的资料面板
    profileSetup: false,
    currentUserId: null,
    draftNickname: '',
    draftAvatarPath: '',
    draftAvatarUrl: '',
    draftAvatarInitial: '',
    draftAvatarBg: '',
    savingProfile: false
  },

  onShow: function () {
    var now = new Date()
    this.setData({
      todayLabel: format.dateLabel(now),
      greeting: view.greetingOf(now.getHours())
    })
    // 切回首页也刷一次角标，别等进收件箱才知道有事
    badge.refresh()

    if (!auth.isLoggedIn()) {
      this.setData({ loading: false, failed: false, needLogin: true })
      return
    }
    this.load()
  },

  onPullDownRefresh: function () {
    if (this.data.needLogin) {
      wx.stopPullDownRefresh()
      return
    }
    this.load().then(function () {
      wx.stopPullDownRefresh()
    })
  },

  /**
   * 首页数据。
   *
   * <p>先验 `/auth/me` 再拉关系：令牌可能指向一个**已经被删掉的用户**
   * （重置开发库之后就是这样）。先验一次，请求层会重登并重放，
   * 后面的关系请求就一定用的是新令牌，不会出现"资料是新的、数据是旧的"。
   */
  load: function () {
    var self = this
    if (!auth.isLoggedIn()) {
      this.setData({ loading: false, failed: false, needLogin: true })
      return Promise.resolve()
    }

    this.setData({ loading: true, failed: false, needLogin: false })

    return request
      .get('/api/v1/auth/me')
      .then(function (me) {
        self.applyProfile(me)
        self.maybePromptProfile(me)
        return request.get('/api/v1/me/relations')
      })
      .then(function (data) {
        var supervised = (data.asSupervised || []).map(view.mapSupervised)
        var supervisor = (data.asSupervisor || []).map(view.mapSupervisor)
        var broken = (data.broken || []).map(view.mapBroken)
        self.setData({
          loading: false,
          failed: false,
          isEmpty: supervised.length === 0 && supervisor.length === 0 && broken.length === 0,
          asSupervised: supervised,
          asSupervisor: supervisor,
          broken: broken
        })
      })
      .catch(function (err) {
        // 重登之后还是登录态失效：把 token 丢掉，露出登录按钮
        if (err && (err.code === 40101 || err.code === 40405)) {
          session.reset()
          self.setData({ loading: false, failed: false, needLogin: true, loginFailed: true })
          return
        }
        self.setData({ loading: false, failed: true })
      })
  },

  // ---------- 登录 ----------

  onLogin: function () {
    var self = this
    if (this.data.loggingIn) {
      return
    }
    this.setData({ loggingIn: true, loginFailed: false })

    return session
      .signIn()
      .then(function () {
        self.setData({ loggingIn: false, needLogin: false })
        return self.load()
      })
      .catch(function () {
        self.setData({ loggingIn: false, needLogin: true, loginFailed: true })
      })
  },

  onRetry: function () {
    if (!auth.isLoggedIn()) {
      this.setData({ loading: false, failed: false, needLogin: true })
      return
    }
    this.load()
  },

  // ---------- 资料面板 ----------

  /**
   * 把当前用户资料灌进首页状态，同时准备好资料面板的草稿值。
   */
  applyProfile: function (me) {
    var face = avatar.avatarOf(me.nickname, me.userId)
    var patch = {
      currentUserId: me.userId,
      draftAvatarInitial: face.initial,
      draftAvatarBg: face.background
    }
    // 面板开着的时候不要用服务端的旧资料覆盖用户刚选的草稿
    // （从原生头像选择器回来时页面可能重新 onShow）
    if (!this.data.profileSetup) {
      patch.draftNickname = me.nickname
      patch.draftAvatarPath = me.avatarUrl || ''
      patch.draftAvatarUrl = url.absolute(me.avatarUrl)
    }
    this.setData(patch)
  },

  /**
   * 资料还是默认值（「微信用户」+ 无头像）就自动弹面板。
   *
   * <p>微信不允许代码自动拉起头像选择器，所以这里弹的是**面板**，
   * 用户点一下「用微信头像」才会打开微信的原生选择器。
   * 点过「以后再说」就按 userId 记住，不反复骚扰。
   */
  maybePromptProfile: function (me) {
    if (me.nickname !== DEFAULT_NICKNAME || me.avatarUrl) {
      return
    }
    if (wx.getStorageSync(PROFILE_SKIP_PREFIX + me.userId)) {
      return
    }
    this.setData({ profileSetup: true })
  },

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

  onProfileAvatarError: function (e) {
    console.warn('资料头像预览失败', e.detail && e.detail.errMsg)
    this.setData({ draftAvatarUrl: '' })
  },

  onNicknameInput: function (e) {
    this.setData({ draftNickname: e.detail.value })
  },

  onSaveProfile: function (e) {
    var self = this
    if (this.data.savingProfile) {
      return
    }
    // 以 form 提交的值优先：开发者工具里选择微信昵称不会触发 bindinput，
    // this.data.draftNickname 会停在旧值，直接拿它保存等于没改。
    var nickname = submittedNickname(e, this.data.draftNickname)
    if (!nickname) {
      wx.showToast({ title: '先填个昵称', icon: 'none' })
      return
    }

    this.setData({ savingProfile: true, draftNickname: nickname })
    return request
      .post('/api/v1/users/profile', {
        nickname: nickname,
        avatarUrl: this.data.draftAvatarPath
      })
      .then(function (me) {
        self.setData({ savingProfile: false, profileSetup: false })
        self.applyProfile(me)
        wx.showToast({ title: '好了', icon: 'success' })
      })
      .catch(function () {
        self.setData({ savingProfile: false })
      })
  },

  onSkipProfile: function () {
    if (this.data.currentUserId) {
      wx.setStorageSync(PROFILE_SKIP_PREFIX + this.data.currentUserId, true)
    }
    this.setData({ profileSetup: false })
  },

  // ---------- 跳转 ----------

  /**
   * 点卡片进目标详情。
   *
   * <p>打卡、改标题、勾清单都在详情页里做 —— 首页只负责"今天是什么状态"，
   * 不再放「去打卡」「看动态」这类按钮（T-042）。
   */
  onOpenGoal: function (e) {
    var goalId = e.currentTarget.dataset.goalid
    if (!goalId) {
      return
    }
    wx.navigateTo({ url: '/pages/goal/goal?goalId=' + goalId })
  },

  /**
   * 头像加载失败 → 退回首字母头像。
   *
   * <p>不处理会留一个空白圆，看起来像"头像功能坏了"。
   * 常见原因是服务端返回了**相对路径**（`/uploads/...`）——
   * 小程序会把它当成包内本地文件，压根不联网，所以请求日志里一条都没有。
   */
  onAvatarError: function (e) {
    var index = e.currentTarget.dataset.index
    var side = e.currentTarget.dataset.side
    var key = side === 'supervisor' ? 'asSupervisor' : 'asSupervised'
    var field = side === 'supervisor' ? 'supervisedAvatarUrl' : 'supervisorAvatarUrl'
    console.warn('头像加载失败', side, index, e.detail && e.detail.errMsg)

    var list = this.data[key].slice()
    if (!list[index]) {
      return
    }
    list[index] = Object.assign({}, list[index])
    list[index][field] = ''
    var patch = {}
    patch[key] = list
    this.setData(patch)
  },

  onInvite: function () {
    wx.navigateTo({ url: '/pages/invite/invite' })
  }
})

/**
 * 取表单提交的昵称。
 *
 * <p>type="nickname" 选择微信昵称时，开发者工具不会触发 bindinput（真机正常），
 * data 里的草稿会停在旧值；form 提交的 e.detail.value 才是输入框的真实内容。
 * 没有事件时（单测、旧调用）退回草稿值。
 */
function submittedNickname(e, draft) {
  var fromForm = e && e.detail && e.detail.value ? e.detail.value.nickname : undefined
  var value = fromForm === undefined || fromForm === null ? draft : fromForm
  return (value || '').trim()
}
