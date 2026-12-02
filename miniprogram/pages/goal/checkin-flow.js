// 目标详情页的清单勾选与打卡入口。
//
// 勾完最后一项自动去打卡只是**省一步**，不是硬规则：没勾完也能打卡，
// 但先确认一下，避免把没做完的项当成做完了。
const request = require('../../utils/request.js')

// 先让用户看到“都勾完了”，再跳打卡页。1 秒足够看清提示，又不至于等太久。
const CHECKIN_DELAY_MS = 1000

const mixin = {
  /**
   * 勾一项。**单向**：勾上之后不能取消。
   *
   * <p>「做完了」是既成事实，不是开关。模板里已完成项压根不绑这个事件，
   * 这里再兜一层：已完成的直接忽略，请求也只发 {@code done: true}。
   */
  onTick: function (e) {
    var self = this
    var itemId = e.currentTarget.dataset.id
    if (!this.data.goal || !this.data.goal.canTickItems) {
      return Promise.resolve()
    }

    var item = this.data.items.filter(function (it) {
      return it.id === itemId
    })[0]
    if (!item || item.done) {
      return Promise.resolve()
    }

    // 先改本地，失败再回滚 —— 勾选要立刻有反馈
    var items = this.data.items.map(function (it) {
      return it.id === itemId ? Object.assign({}, it, { done: true }) : it
    })
    this.setData({ items: items })
    this._ticking = (this._ticking || 0) + 1

    return request
      .patch('/api/v1/goals/' + this.data.goalId + '/items/' + itemId, { done: true })
      .catch(function () {
        var restored = self.data.items.map(function (it) {
          return it.id === itemId ? Object.assign({}, it, { done: false }) : it
        })
        self.setData({ items: restored })
      })
      .then(function () {
        self._ticking = (self._ticking || 1) - 1
        self.maybeAutoCheckin()
      })
  },

  /**
   * 有未勾选的项也允许打卡，但先告诉用户“这些项不会自动完成”。
   */
  onCheckIn: function () {
    var self = this
    var items = this.data.items || []
    var unchecked = items.filter(function (it) {
      return !it.done
    }).length

    if (unchecked === 0) {
      this.navigateToCheckin()
      return
    }

    wx.showModal({
      title: '确定现在打卡？',
      content: '还有 ' + unchecked + ' 项没完成，打卡后它们不会自动完成。',
      cancelText: '回去勾',
      confirmText: '确定打卡',
      success: function (res) {
        if (res.confirm) {
          self.navigateToCheckin()
        }
      }
    })
  },

  /**
   * 勾完最后一项时先提示，再进打卡页。
   *
   * <p>只在勾选请求成功之后调用；不在页面加载时判断，避免一进来就被带走。
   */
  maybeAutoCheckin: function () {
    var goal = this.data.goal
    var items = this.data.items || []
    if (this._ticking > 0 || this._goingToCheckin || this._checkinScheduled) {
      return
    }
    if (!goal || !goal.canCheckIn || items.length === 0) {
      return
    }
    if (!items.every(function (it) { return it.done })) {
      return
    }

    var self = this
    var delay = this._checkinDelay === undefined ? CHECKIN_DELAY_MS : this._checkinDelay
    this._checkinScheduled = true
    wx.showToast({ title: '都勾完了，去打卡', icon: 'success', duration: delay })
    this._checkinTimer = setTimeout(function () {
      self._checkinTimer = null
      self._checkinScheduled = false
      // 提示期间用户可能已经离开页面，别在后台把人拽进打卡页
      if (self._visible) {
        self.navigateToCheckin()
      }
    }, delay)
  },

  navigateToCheckin: function () {
    var self = this
    var goal = this.data.goal
    if (!goal || !goal.canCheckIn || this._goingToCheckin) {
      return
    }
    this._goingToCheckin = true
    // 子项全部勾完 = 今天的事做完了，打卡页不该再给「改期」这条路。
    // 没有子项时不算「都做完了」，改期仍然可用。
    var items = this.data.items || []
    var allDone = items.length > 0 && items.every(function (it) {
      return it.done
    })
    wx.navigateTo({
      url:
        '/pages/checkin/checkin?goalId=' +
        goal.id +
        '&title=' +
        encodeURIComponent(goal.title) +
        '&dueDate=' +
        goal.dueDate +
        '&allDone=' +
        (allDone ? '1' : '0'),
      fail: function () {
        self._goingToCheckin = false
      }
    })
  }
}

module.exports = {
  mixin: mixin,
  CHECKIN_DELAY_MS: CHECKIN_DELAY_MS
}
