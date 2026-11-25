const request = require('../../utils/request.js')
const format = require('../../utils/format.js')

Page({
  data: {
    supervisedId: '',
    supervisorId: '',
    loading: true,
    list: []
  },

  onLoad: function (query) {
    this.setData({
      supervisedId: (query && query.supervisedId) || '',
      supervisorId: (query && query.supervisorId) || ''
    })
    this.load()
  },

  load: function () {
    var self = this
    // 参数缺失或拼坏（历史 bug 会拼出 supervisorId=undefined）时直接当空，
    // 不要发出去换一个 40003 弹框
    if (!isId(this.data.supervisedId) || !isId(this.data.supervisorId)) {
      this.setData({ loading: false })
      return
    }
    return request
      .get(
        '/api/v1/relations/' +
          this.data.supervisedId +
          '/' +
          this.data.supervisorId +
          '/events?page=1&size=50'
      )
      .then(function (data) {
        var list = (data.list || []).map(function (item) {
          return Object.assign({}, item, {
            label: format.eventLabel(item.type),
            timeText: format.timeLabel(item.createdAt),
            completedText: item.completedAt ? format.timeLabel(item.completedAt) : '',
            commentList: (item.comments || []).map(function (comment) {
              return Object.assign({}, comment, { timeText: format.timeLabel(comment.createdAt) })
            })
          })
        })
        self.setData({ loading: false, list: list })
      })
      .catch(function () {
        self.setData({ loading: false })
      })
  }
})

/**
 * 是不是一个能拼进 URL 的 id。
 *
 * <p>光判断真假不够 —— 字符串 'undefined' 是真值，拼出去后端会 400。
 */
function isId(value) {
  return value !== null && value !== undefined && value !== '' && value !== 'undefined' && value !== 'null'
}
