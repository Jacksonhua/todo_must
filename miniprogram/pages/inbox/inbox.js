const request = require('../../utils/request.js')
const format = require('../../utils/format.js')
const avatar = require('../../utils/avatar.js')

Page({
  data: {
    loading: true,
    list: [],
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

  load: function () {
    var self = this
    return request
      .get('/api/v1/events?unread=false&page=1&size=50')
      .then(function (data) {
        var list = (data.list || []).map(function (item) {
          var face = avatar.avatarOf(item.supervisedNickname, item.supervisedNickname)
          return Object.assign({}, item, {
            label: format.eventLabel(item.type),
            timeText: format.timeLabel(item.createdAt),
            avatarInitial: face.initial,
            avatarBg: face.background
          })
        })
        self.setData({ loading: false, list: list, total: data.total || 0 })
        self.updateBadge(list)
      })
      .catch(function () {
        self.setData({ loading: false })
      })
  },

  /** 未读数放到 tabBar 上，打开就知道有没有新消息。 */
  updateBadge: function (list) {
    var unread = list.filter(function (item) {
      return !item.readAt
    }).length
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
