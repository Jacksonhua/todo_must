const request = require('../../utils/request.js')
const subscribe = require('../../utils/subscribe.js')

Page({
  data: {
    title: '',
    code: '',
    expiresAt: '',
    submitting: false,
    // 清单（可选，0~5 项）
    items: [],
    // WXML 表达式里不能写 &lt; / <，所以在 JS 里算好
    canAddItem: true
  },

  onTitleInput: function (e) {
    this.setData({ title: e.detail.value })
  },

  // ---------- 清单（可选） ----------

  onAddItem: function () {
    if (!this.data.canAddItem) {
      wx.showToast({ title: '最多 5 项', icon: 'none' })
      return
    }
    var items = this.data.items.concat([
      { title: '', important: false, urgent: false, repeatDaily: false }
    ])
    this.setData({ items: items, canAddItem: items.length < 5 })
  },

  onItemTitleInput: function (e) {
    var index = e.currentTarget.dataset.index
    var items = this.data.items.slice()
    items[index] = Object.assign({}, items[index], { title: e.detail.value })
    this.setData({ items: items })
  },

  onToggleFlag: function (e) {
    var index = e.currentTarget.dataset.index
    var field = e.currentTarget.dataset.field
    var items = this.data.items.slice()
    var next = Object.assign({}, items[index])
    next[field] = !next[field]
    items[index] = next
    this.setData({ items: items })
  },

  onRemoveItem: function (e) {
    var index = e.currentTarget.dataset.index
    var items = this.data.items.slice()
    items.splice(index, 1)
    this.setData({ items: items, canAddItem: items.length < 5 })
  },

  onCreate: function () {
    var self = this
    var title = this.data.title.trim()

    if (!title) {
      wx.showToast({ title: '先写下你今天要做的事', icon: 'none' })
      return
    }
    // 清单是可选的整体：空行不允许，但可以一项都不填
    var items = this.data.items.filter(function (item) {
      return (item.title || '').trim()
    })
    if (items.length !== this.data.items.length) {
      wx.showToast({ title: '清单里有空白项，删掉或填上', icon: 'none' })
      return
    }
    if (this.data.submitting) {
      return
    }
    this.setData({ submitting: true })

    // 这一次点击同时申请两个模板：被监督者既要收日常提醒，也要收断卡通知
    subscribe.request(['daily', 'break']).then(function (granted) {
      return request
        .post('/api/v1/relations/invitations', {
          title: title,
          items: items,
          grantedDaily: granted.daily,
          grantedBreak: granted.break
        })
        .then(function (data) {
          self.setData({ submitting: false, code: data.code, expiresAt: data.expiresAt })
        })
        .catch(function () {
          self.setData({ submitting: false })
        })
    })
  },

  onCopy: function () {
    if (!this.data.code) {
      return
    }
    wx.setClipboardData({ data: this.data.code })
  },

  onShareAppMessage: function () {
    return {
      title: '来监督我',
      path: '/pages/accept/accept?code=' + this.data.code
    }
  }
})
