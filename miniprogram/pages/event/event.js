const request = require('../../utils/request.js')
const config = require('../../config.js')
const format = require('../../utils/format.js')
const avatar = require('../../utils/avatar.js')
const badge = require('../../utils/badge.js')

Page({
  data: {
    eventId: '',
    label: '',
    goalTitle: '',
    note: '',
    completedAt: '',
    createdAt: '',
    readAt: '',
    confirmedAt: '',
    confirmedText: '',
    // 「未完成」事件后来补上了的时刻（只在这种情况下才有值）
    lateText: '',
    isMissed: false,
    // 补上后的未完成事件：还能评论，但不再确认（确认 = 授权一次订阅）
    superseded: false,
    // 固定评论栏离底部 = 键盘高度
    keyboardHeight: 0,
    supervisedNickname: '',
    avatarInitial: '',
    avatarBg: '',
    comments: [],
    content: '',
    confirmLabel: '评论并确认',
    submitting: false,
    // 只有监督者能评论/确认；被监督者从「对方回应」进来时是只读
    canInteract: true
  },

  onLoad: function (query) {
    this.setData({ eventId: (query && query.eventId) || '' })
    this.load()
    this.markRead()
  },

  load: function () {
    var self = this
    return request
      .get('/api/v1/events/' + this.data.eventId)
      .then(function (data) {
        var face = avatar.avatarOf(data.supervisedNickname, data.supervisedNickname)
        var isMissed = data.type === 'NOT_COMPLETED'
        var superseded = isMissed && !!data.goalCompletedAt
        self.setData({
          label: format.eventLabel(data.type, data.lateCompletion),
          /**
           * 按钮文案要跟事件类型对得上：
           *   完成   → 评论并确认（我认可你做到了，同意继续提醒）
           *   未完成 → 评论，并继续接收提醒（不是"认可你没做"）
           *   补上后的未完成 → 只评论（那条提醒已经过期，不再补额度）
           * 两种都只弹一次微信授权、都只 +1 一次（后端条件更新保证）。
           */
          confirmLabel: superseded ? '评论' : (isMissed ? '评论，并继续接收提醒' : '评论并确认'),
          isMissed: isMissed,
          superseded: superseded,
          goalTitle: data.goalTitle,
          note: data.note,
          completedAt: data.completedAt ? format.timeLabel(data.completedAt) : '',
          createdAt: data.createdAt ? format.timeLabel(data.createdAt) : '',
          readAt: data.readAt,
          confirmedAt: data.confirmedAt,
          confirmedText: data.confirmedAt ? format.timeLabel(data.confirmedAt) : '',
          lateText: data.goalCompletedAt ? format.timeLabel(data.goalCompletedAt) : '',
          supervisedNickname: data.supervisedNickname,
          avatarInitial: face.initial,
          avatarBg: face.background,
          canInteract: data.canInteract !== false,
          comments: (data.comments || []).map(function (comment) {
            return Object.assign({}, comment, { timeText: format.timeLabel(comment.createdAt) })
          })
        })
      })
      .catch(function () {})
  },

  markRead: function () {
    if (!this.data.eventId) {
      return
    }
    request.post('/api/v1/events/' + this.data.eventId + '/read', null, { silent: true })
  },

  onContentInput: function (e) {
    this.setData({ content: e.detail.value })
  },

  /** 键盘弹起时把评论栏顶上去，别让键盘盖住。 */
  onKeyboardHeight: function (e) {
    var height = (e && e.detail && e.detail.height) || 0
    if (height !== this.data.keyboardHeight) {
      this.setData({ keyboardHeight: height })
    }
  },

  /** 失焦兜底：个别机型不收 height=0 的事件。 */
  onCommentBlur: function () {
    if (this.data.keyboardHeight !== 0) {
      this.setData({ keyboardHeight: 0 })
    }
  },

  /**
   * 评论 + 确认。
   *
   * <p>确认 = 再授权一次提醒，所以要弹微信订阅弹窗。但**已经确认过的事件不再弹** ——
   * 每条消息都弹一次会把用户逼疯。已经确认过的就只评论。
   *
   * <p>21:00 的「未完成」如果后来被补上了（superseded），只允许评论：
   * 那条提醒已经过期，再确认就等于给一条无效提醒补额度。
   */
  onSubmit: function () {
    var self = this

    // 被监督者只能看，不给任何写入口（后端也会 403，这里是别把按钮亮出来）
    if (!this.data.canInteract) {
      return
    }
    if (this.data.submitting) {
      return
    }
    var content = this.data.content.trim()
    if (!content && this.data.superseded) {
      wx.showToast({ title: '说点什么再发', icon: 'none' })
      return
    }
    if (!content && !this.data.confirmedAt) {
      wx.showToast({ title: '说点什么，或者确认一下', icon: 'none' })
      return
    }

    if (this.data.confirmedAt || this.data.superseded || !config.SUBSCRIBE_TEMPLATE_DAILY_ID) {
      this.doInteract(false)
      return
    }

    this.setData({ submitting: true })
    wx.requestSubscribeMessage({
      tmplIds: [config.SUBSCRIBE_TEMPLATE_DAILY_ID],
      complete: function (res) {
        self.doInteract(res[config.SUBSCRIBE_TEMPLATE_DAILY_ID] === 'accept')
      }
    })
  },

  doInteract: function (grantedDaily) {
    var self = this
    request
      .post('/api/v1/events/' + this.data.eventId + '/interactions', {
        content: this.data.content.trim(),
        grantedDaily: !!grantedDaily
      })
      .then(function (data) {
        self.setData({ content: '', submitting: false })
        if (data && data.confirmed) {
          wx.showToast({ title: '已确认，还能提醒 ' + data.remainingCount + ' 次', icon: 'none' })
        } else {
          // 没拿到订阅授权（没配模板 / 用户拒绝）：事件照样算处理完，只是不加提醒次数
          wx.showToast({ title: '已处理', icon: 'success' })
        }
        // 确认后待处理少一条，角标马上更新
        badge.refresh()
        self.load()
      })
      .catch(function () {
        self.setData({ submitting: false })
      })
  }
})
