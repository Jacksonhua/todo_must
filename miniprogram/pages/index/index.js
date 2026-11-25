const request = require('../../utils/request.js')
const format = require('../../utils/format.js')
const avatar = require('../../utils/avatar.js')
const url = require('../../utils/url.js')

Page({
  data: {
    loading: true,
    failed: false,
    isEmpty: false,
    todayLabel: '',
    greeting: '',
    heroText: '一起把今天该做的事做完',
    asSupervised: [],
    asSupervisor: []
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
    var now = new Date()
    this.setData({
      todayLabel: format.dateLabel(now),
      greeting: greetingOf(now.getHours())
    })

    return request
      .get('/api/v1/me/relations')
      .then(function (data) {
        var supervised = (data.asSupervised || []).map(mapSupervised)
        var supervisor = (data.asSupervisor || []).map(mapSupervisor)
        self.setData({
          loading: false,
          failed: false,
          isEmpty: supervised.length === 0 && supervisor.length === 0,
          asSupervised: supervised,
          asSupervisor: supervisor
        })
      })
      .catch(function () {
        // 没有登录页，所以首屏失败必须自己给一个重试入口，
        // 否则就是一屏什么都点不了的白板
        self.setData({ loading: false, failed: true })
      })
  },

  onRetry: function () {
    this.setData({ loading: true, failed: false })
    this.load()
  },

  onCheckIn: function (e) {
    var goalId = e.currentTarget.dataset.goalid
    var title = e.currentTarget.dataset.title || ''
    var dueDate = e.currentTarget.dataset.duedate || ''
    if (!goalId) {
      return
    }
    wx.navigateTo({
      url:
        '/pages/checkin/checkin?goalId=' +
        goalId +
        '&title=' +
        encodeURIComponent(title) +
        '&dueDate=' +
        dueDate
    })
  },

  onOpenRelation: function (e) {
    var supervisedId = e.currentTarget.dataset.supervised
    var supervisorId = e.currentTarget.dataset.supervisor
    wx.navigateTo({
      url: '/pages/relation/relation?supervisedId=' + supervisedId + '&supervisorId=' + supervisorId
    })
  },

  /**
   * 头像加载失败 → 退回首字母头像。
   *
   * <p>不处理会留一个空白圆，看起来像"头像功能坏了"。
   * 常见原因是服务端返回了**相对路径**（`/uploads/...`）——
   * 小程序会把它当成包内本地文件，压根不联网，所以请求日志里一条都没有。
   */
  onAvatarError: function (e) {
    var index = e.currentTarget.dataset.index
    var side = e.currentTarget.dataset.side
    var key = side === 'supervisor' ? 'asSupervisor' : 'asSupervised'
    var field = side === 'supervisor' ? 'supervisedAvatarUrl' : 'supervisorAvatarUrl'
    console.warn('头像加载失败', side, index, e.detail && e.detail.errMsg)

    var list = this.data[key].slice()
    if (!list[index]) {
      return
    }
    list[index] = Object.assign({}, list[index])
    list[index][field] = ''
    var patch = {}
    patch[key] = list
    this.setData(patch)
  },

  onInvite: function () {
    wx.navigateTo({ url: '/pages/invite/invite' })
  }
})

function mapSupervised(item) {
  var face = avatar.avatarOf(item.supervisorNickname, item.supervisorId)
  return Object.assign({}, item, {
    hasGoal: !!item.currentGoal,
    dueLabel: format.dueLabel(item.currentGoal ? item.currentGoal.dueDate : null),
    // 服务端存的是相对路径（/uploads/xxx.jpg），<image src> 要绝对地址
    supervisorAvatarUrl: url.absolute(item.supervisorAvatarUrl),
    supervisorAvatarInitial: face.initial,
    supervisorAvatarBg: face.background
  })
}

function mapSupervisor(item) {
  var face = avatar.avatarOf(item.supervisedNickname, item.supervisedId)
  return Object.assign({}, item, {
    hasGoal: !!item.currentGoal,
    dueLabel: format.dueLabel(item.currentGoal ? item.currentGoal.dueDate : null),
    daysText: format.daysSinceText(item.daysSinceLastCheckin),
    supervisedAvatarUrl: url.absolute(item.supervisedAvatarUrl),
    supervisedAvatarInitial: face.initial,
    supervisedAvatarBg: face.background
  })
}

function greetingOf(hour) {
  if (hour < 6) {
    return '还没睡呀'
  }
  if (hour < 11) {
    return '早上好'
  }
  if (hour < 14) {
    return '中午好'
  }
  if (hour < 18) {
    return '下午好'
  }
  return '晚上好'
}
