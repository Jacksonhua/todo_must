const request = require('../../utils/request.js')
const config = require('../../config.js')
const format = require('../../utils/format.js')
const avatar = require('../../utils/avatar.js')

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
    supervisedNickname: '',
    avatarInitial: '',
    avatarBg: '',
    comments: [],
    content: '',
    submitting: false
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
        self.setData({
          label: format.eventLabel(data.type),
          goalTitle: data.goalTitle,
          note: data.note,
          completedAt: data.completedAt ? format.timeLabel(data.completedAt) : '',
          createdAt: data.createdAt ? format.timeLabel(data.createdAt) : '',
          readAt: data.readAt,
          confirmedAt: data.confirmedAt,
          supervisedNickname: data.supervisedNickname,
          avatarInitial: face.initial,
          avatarBg: face.background,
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

  /**
   * 评论 + 确认。
   *
   * <p>确认 = 再授权一次提醒，所以要弹微信订阅弹窗。但**已经确认过的事件不再弹** ——
   * 每条消息都弹一次会把用户逼疯。已经确认过的就只评论。
   */
  onSubmit: function () {
    var self = this

    if (this.data.submitting) {
      return
    }
    if (!this.data.content.trim() && !this.data.confirmedAt) {
      wx.showToast({ title: '说点什么，或者确认一下', icon: 'none' })
      return
    }

    if (this.data.confirmedAt || !config.SUBSCRIBE_TEMPLATE_ID) {
      this.doInteract(false)
      return
    }

    this.setData({ submitting: true })
    wx.requestSubscribeMessage({
      tmplIds: [config.SUBSCRIBE_TEMPLATE_ID],
      complete: function (res) {
        self.doInteract(res[config.SUBSCRIBE_TEMPLATE_ID] === 'accept')
      }
    })
  },

  doInteract: function (granted) {
    var self = this
    request
      .post('/api/v1/events/' + this.data.eventId + '/interactions', {
        content: this.data.content.trim(),
        granted: granted
      })
      .then(function (data) {
        self.setData({ content: '', submitting: false })
        if (data && data.confirmed) {
          wx.showToast({ title: '已确认，还能提醒 ' + data.remainingCount + ' 次', icon: 'none' })
        } else {
          wx.showToast({ title: '已评论', icon: 'success' })
        }
        self.load()
      })
      .catch(function () {
        self.setData({ submitting: false })
      })
  }
})
