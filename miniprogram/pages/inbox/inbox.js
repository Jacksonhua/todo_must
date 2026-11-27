const request = require('../../utils/request.js')
const format = require('../../utils/format.js')
const avatar = require('../../utils/avatar.js')

Page({
  data: {
    loading: true,
    failed: false,
    // 我作为监督者：等我处理的事件
    list: [],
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

  /** 未读数放到 tabBar 上，两个视角合起来算。 */
  updateBadge: function (list, feedback) {
    var inboxUnread = list.filter(function (item) {
      return !item.readAt
    }).length
    var feedbackUnread = feedback.filter(function (item) {
      return item.unread
    }).length
    var unread = inboxUnread + feedbackUnread
    if (unread > 0) {
      wx.setTabBarBadge({ index: 1, text: unread > 99 ? '99+' : String(unread) })
    } else {
      wx.removeTabBarBadge({ index: 1 })
    }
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
  var face = avatar.avatarOf(item.supervisedNickname, item.supervisedNickname)
  // 21:00 的未完成、后来被补上了：不用再处理，但评论保留
  var superseded = item.type === 'NOT_COMPLETED' && !!item.goalCompletedAt
  // 需要监督者处理：没确认、没被补打卡结案、也不是中性的改期记录
  var pending = !item.confirmedAt && !superseded && item.type !== 'POSTPONED'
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
