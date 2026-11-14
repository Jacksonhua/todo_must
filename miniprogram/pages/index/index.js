const request = require('../../utils/request.js')
const format = require('../../utils/format.js')

Page({
  data: {
    loading: true,
    asSupervised: [],
    asSupervisor: []
  },

  onShow: function () {
    this.load()
  },

  onPullDownRefresh: function () {
    var self = this
    this.load().then(function () {
      wx.stopPullDownRefresh()
    })
  },

  load: function () {
    var self = this
    return request
      .get('/api/v1/me/relations')
      .then(function (data) {
        self.setData({
          loading: false,
          asSupervised: (data.asSupervised || []).map(function (item) {
            return Object.assign({}, item, {
              hasGoal: !!item.currentGoal,
              dueLabel: format.dueLabel(item.currentGoal ? item.currentGoal.dueDate : null)
            })
          }),
          asSupervisor: (data.asSupervisor || []).map(function (item) {
            return Object.assign({}, item, {
              hasGoal: !!item.currentGoal,
              dueLabel: format.dueLabel(item.currentGoal ? item.currentGoal.dueDate : null),
              daysText: format.daysSinceText(item.daysSinceLastCheckin)
            })
          })
        })
      })
      .catch(function () {
        self.setData({ loading: false })
      })
  },

  onCheckIn: function (e) {
    var goalId = e.currentTarget.dataset.goalid
    if (!goalId) {
      return
    }
    wx.navigateTo({ url: '/pages/checkin/checkin?goalId=' + goalId })
  },

  onOpenRelation: function (e) {
    var supervisedId = e.currentTarget.dataset.supervised
    var supervisorId = e.currentTarget.dataset.supervisor
    wx.navigateTo({
      url: '/pages/relation/relation?supervisedId=' + supervisedId + '&supervisorId=' + supervisorId
    })
  },

  onInvite: function () {
    wx.navigateTo({ url: '/pages/invite/invite' })
  }
})
