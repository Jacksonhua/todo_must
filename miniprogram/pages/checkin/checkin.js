const request = require('../../utils/request.js')
const format = require('../../utils/format.js')

Page({
  data: {
    goalId: '',
    title: '',
    dueDate: '',
    dueLabel: '',
    note: '',
    nextTitle: '',
    canSubmit: false,
    submitting: false
  },

  onLoad: function (query) {
    var title = (query && query.title) || ''
    this.setData({
      goalId: (query && query.goalId) || '',
      title: decodeURIComponent(title),
      dueDate: (query && query.dueDate) || '',
      dueLabel: format.dueLabel((query && query.dueDate) || null)
    })
  },

  onNoteInput: function (e) {
    this.setData({ note: e.detail.value })
  },

  onNextTitleInput: function (e) {
    var nextTitle = e.detail.value
    this.setData({
      nextTitle: nextTitle,
      canSubmit: !!nextTitle.trim()
    })
  },

  onPostpone: function () {
    if (!this.data.goalId) {
      return
    }
    wx.navigateTo({
      url:
        '/pages/postpone/postpone?goalId=' +
        this.data.goalId +
        '&title=' +
        encodeURIComponent(this.data.title)
    })
  },

  onSubmit: function () {
    var self = this
    var nextTitle = this.data.nextTitle.trim()

    // 按钮已经禁用了，这里再拦一道 —— 不依赖 UI 状态
    if (!nextTitle) {
      wx.showToast({ title: '得填下一个目标，链条不能断', icon: 'none' })
      return
    }
    if (this.data.submitting) {
      return
    }
    this.setData({ submitting: true })

    request
      .post('/api/v1/goals/' + this.data.goalId + '/complete', {
        note: this.data.note.trim(),
        nextTitle: nextTitle
      })
      .then(function () {
        wx.showToast({ title: '打卡成功，明天也要加油', icon: 'success' })
        setTimeout(function () {
          wx.navigateBack()
        }, 1200)
      })
      .catch(function () {
        self.setData({ submitting: false })
      })
  }
})
