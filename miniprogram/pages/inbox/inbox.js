const request = require('../../utils/request.js')
const format = require('../../utils/format.js')
const avatar = require('../../utils/avatar.js')
const badge = require('../../utils/badge.js')

Page({
  data: {
    loading: true,
    failed: false,
    // 全部事件（保持原样，角标和测试都用它）
    list: [],
    // 「等我处理」：收到、还没确认、需要我动手的
    todoList: [],
    // 「消息」：纯告知（邀请被接受、21:00 自提醒）和已经处理完的
    messageList: [],
    // 我作为被监督者：监督者对我的评论 / 确认
    feedback: [],
    total: 0
  },

  onShow: function () {
    this.load()
  },

  onPullDownRefresh: function () {
    this.load().then(function () {
      wx.stopPullDownRefresh()
    })
  },

  onRetry: function () {
    this.setData({ loading: true, failed: false })
    this.load()
  },

  /**
   * 两个视角一起拉。
   *
   * <p>一个人可以同时"被 A 监督"又"监督 B"，所以这两块都要：
   * 上面是我要处理的，下面是我收到的回应。
   */
  load: function () {
    var self = this
    return Promise.all([
      request.get('/api/v1/events?unread=false&page=1&size=50'),
      request.get('/api/v1/events/feedback?size=50')
    ])
      .then(function (results) {
        var inbox = results[0] || {}
        var list = (inbox.list || []).map(mapEvent)
        var feedback = (results[1] || []).map(mapFeedback)
        self.setData({
          loading: false,
          failed: false,
          list: list,
          todoList: list.filter(function (item) {
            return item.pending
          }),
          messageList: list.filter(function (item) {
            return !item.pending
          }),
          feedback: feedback,
          total: inbox.total || 0
        })
        self.updateBadge(list, feedback)
      })
      .catch(function () {
        // 不能静默留白：否则看起来像"没有任何消息"
        self.setData({ loading: false, failed: true })
      })
  },

  /** 角标 = 待处理 + 对方回应未读（**不是按未读算**：看过但没确认还是要处理） */
  updateBadge: function (list, feedback) {
    var pending = list.filter(function (item) {
      return item.pending
    }).length
    var feedbackUnread = feedback.filter(function (item) {
      return item.unread
    }).length
    badge.set(pending + feedbackUnread)
  },

  onOpen: function (e) {
    var id = e.currentTarget.dataset.id
    if (!id) {
      return
    }
    wx.navigateTo({ url: '/pages/event/event?eventId=' + id })
  }
})

function mapEvent(item) {
  var face = avatar.avatarOf(item.counterpartNickname, item.counterpartNickname)
  // 21:00 的未完成、后来被补上了：不用再处理，但评论保留
  var superseded = item.type === 'NOT_COMPLETED' && !!item.goalCompletedAt
  // 需要监督者处理：发给他的行、还没确认、没被补打卡结案。
  // 改期现在也算待办（推迟是契约变更，监督者要确认）；
  // 纯告知（「已接受」、自提醒）由 actionable 挡掉，不用在这里列类型。
  // actionable 只有老后端没有这个字段时才缺省（`!== false`），新后端一定给布尔值。
  var pending = item.actionable !== false && !item.confirmedAt && !superseded
  return Object.assign({}, item, {
    label: format.eventLabel(item.type, item.lateCompletion),
    timeText: format.timeLabel(item.createdAt),
    // 「未完成」事件后来被补上了：把补上的时刻带出来
    lateText: item.goalCompletedAt ? format.timeLabel(item.goalCompletedAt) : '',
    superseded: superseded,
    pending: pending,
    avatarInitial: face.initial,
    avatarBg: face.background
  })
}

/**
 * 「对方回应」的一条：把最近一次回应摘出来放到列表上。
 *
 * <p>只确认没留言、只留言没确认、两样都有，都要能一眼看出来。
 */
function mapFeedback(item) {
  var face = avatar.avatarOf(item.supervisorNickname, item.supervisorNickname)
  var comments = item.comments || []
  var last = comments.length > 0 ? comments[comments.length - 1] : null
  var actions = []
  if (item.confirmedAt) {
    actions.push('确认了')
  }
  if (last) {
    actions.push('评论了')
  }
  return Object.assign({}, item, {
    label: format.eventLabel(item.type),
    responseText: actions.join(' · '),
    commentText: last ? last.content : '',
    responseTime: format.timeLabel((last && last.createdAt) || item.confirmedAt || item.createdAt),
    unread: !item.supervisedReadAt,
    avatarInitial: face.initial,
    avatarBg: face.background
  })
}
