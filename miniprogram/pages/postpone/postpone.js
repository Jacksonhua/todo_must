const request = require('../../utils/request.js')
const format = require('../../utils/format.js')

Page({
  data: {
    goalId: '',
    title: '',
    newTitle: '',
    newDueDate: '',
    todayKey: '',
    submitting: false,
    // 固定底栏离底部 = 键盘高度
    keyboardHeight: 0
  },

  onLoad: function (query) {
    var today = format.todayKey()
    var title = decodeURIComponent((query && query.title) || '')
    this.setData({
      goalId: (query && query.goalId) || '',
      title: title,
      newTitle: title,
      newDueDate: format.plusDays(today, 1),
      todayKey: today
    })
  },

  onDateChange: function (e) {
    this.setData({ newDueDate: e.detail.value })
  },

  onTitleInput: function (e) {
    this.setData({ newTitle: e.detail.value })
  },

  /** 键盘弹起时把底部按钮顶上去，别让键盘盖住。 */
  onKeyboardHeight: function (e) {
    var height = (e && e.detail && e.detail.height) || 0
    if (height !== this.data.keyboardHeight) {
      this.setData({ keyboardHeight: height })
    }
  },

  /** 失焦兜底：个别机型不收 height=0 的事件。 */
  onInputBlur: function () {
    if (this.data.keyboardHeight !== 0) {
      this.setData({ keyboardHeight: 0 })
    }
  },

  onSubmit: function () {
    var self = this

    if (!this.data.goalId) {
      return
    }
    if (this.data.newDueDate < this.data.todayKey) {
      wx.showToast({ title: '不能改到过去的日期', icon: 'none' })
      return
    }
    if (this.data.submitting) {
      return
    }
    this.setData({ submitting: true })

    request
      .post('/api/v1/goals/' + this.data.goalId + '/postpone', {
        newDueDate: this.data.newDueDate,
        // 空字符串 = 沿用原来的标题（后端会这么处理）
        title: this.data.newTitle.trim()
      })
      .then(function () {
        wx.showToast({ title: '改好了，新的一天', icon: 'success' })
        setTimeout(function () {
          wx.navigateBack()
        }, 1200)
      })
      .catch(function () {
        self.setData({ submitting: false })
      })
  }
})
