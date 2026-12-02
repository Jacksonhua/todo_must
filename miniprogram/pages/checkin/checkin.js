const request = require('../../utils/request.js')
const subscribe = require('../../utils/subscribe.js')
const format = require('../../utils/format.js')

Page({
  data: {
    goalId: '',
    title: '',
    dueDate: '',
    dueLabel: '',
    note: '',
    submitting: false,
    // 子项全部勾完：今天已经做完了，不再给「改期」的出口
    allDone: false,
    // 固定底栏离底部 = 键盘高度
    keyboardHeight: 0
  },

  onLoad: function (query) {
    var title = (query && query.title) || ''
    this.setData({
      goalId: (query && query.goalId) || '',
      title: decodeURIComponent(title),
      dueDate: (query && query.dueDate) || '',
      dueLabel: format.dueLabel((query && query.dueDate) || null),
      allDone: (query && query.allDone) === '1'
    })
    // 线上留 1 秒让 toast 看得见；测试里会把它改成 0
    this._redirectDelay = this._redirectDelay === undefined ? 1000 : this._redirectDelay
  },

  onNoteInput: function (e) {
    this.setData({ note: e.detail.value })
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

  onPostpone: function () {
    if (!this.data.goalId || this.data.allDone) {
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

  /**
   * 打卡。
   *
   * <p>打卡页不再要求填「明天的目标」：明天先沿用今天的标题（后端的
   * 「链不可断」校验仍然成立），打卡成功后直接进明天那条目标，
   * 标题和清单在那边改 —— 那页本来就有完整的编辑器。
   */
  onSubmit: function () {
    var self = this
    if (this.data.submitting) {
      return
    }
    var nextTitle = (this.data.title || '').trim()
    this.setData({ submitting: true })

    // 打卡这一次点击顺便申请订阅授权：21:00 的提醒是推给自己的
    return subscribe.request().then(function (granted) {
      return request.post('/api/v1/goals/' + self.data.goalId + '/complete', {
        note: (self.data.note || '').trim(),
        nextTitle: nextTitle,
        grantedDaily: granted
      })
    })
      .then(function (data) {
        var nextGoalId = data && data.nextGoal && data.nextGoal.id
        wx.showToast({ title: '打卡成功，顺手定下明天', icon: 'success' })
        setTimeout(function () {
          if (nextGoalId) {
            // 停在打卡页没意义：直接进明天那条，并在那边把标题编辑器打开，
            // 用户接着就能定明天的目标（清单也在同一页改）
            wx.redirectTo({ url: '/pages/goal/goal?goalId=' + nextGoalId + '&setNext=1' })
          } else {
            wx.navigateBack()
          }
        }, self._redirectDelay)
      })
      .catch(function () {
        self.setData({ submitting: false })
      })
  }
})
