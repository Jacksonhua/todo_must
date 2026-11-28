const request = require('../../utils/request.js')
const format = require('../../utils/format.js')

Page({
  data: {
    goalId: '',
    title: '',
    newTitle: '',
    // 固定「明天」，由服务端算；页面只负责显示
    tomorrowText: '',
    submitting: false,
    // 固定底栏离底部 = 键盘高度
    keyboardHeight: 0
  },

  onLoad: function (query) {
    var title = decodeURIComponent((query && query.title) || '')
    this.setData({
      goalId: (query && query.goalId) || '',
      title: title,
      newTitle: title,
      tomorrowText: format.dayLabel(format.plusDays(format.todayKey(), 1))
    })
    this.loadRelationState()
  },

  /**
   * 取当前目标的详情，只为拿到「已经连续推迟几次」。
   *
   * <p>失败就当 0：拿不到这个数也不该让用户改不了期。
   */
  loadRelationState: function () {
    var self = this
    if (!this.data.goalId) {
      return
    }
    request
      .get('/api/v1/goals/' + this.data.goalId)
      .then(function (data) {
        self.setData({ consecutivePostpones: (data && data.consecutivePostpones) || 0 })
      })
      .catch(function () {})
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
    if (!this.data.goalId) {
      return
    }
    if (this.data.submitting) {
      return
    }
    // 连续第 2 次推迟当天会算缺卡 —— 必须先说清楚，再让他自己决定
    if (this.data.consecutivePostpones >= 1) {
      var self = this
      wx.showModal({
        title: '今天会算缺卡',
        content: '这是连续第二次推迟。今天的豁免会被用掉，没有豁免就断卡。',
        confirmText: '仍然推迟',
        cancelText: '再想想',
        success: function (res) {
          if (res.confirm) {
            self.submit()
          }
        }
      })
      return
    }
    this.submit()
  },

  submit: function () {
    var self = this
    this.setData({ submitting: true })

    request
      .post('/api/v1/goals/' + this.data.goalId + '/postpone', {
        // 不再传日期：新到期日 = 今天 + 1，由服务端算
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
