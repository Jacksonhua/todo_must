const request = require('../../utils/request.js')

Page({
  data: {
    title: '',
    code: '',
    expiresAt: '',
    submitting: false
  },

  onTitleInput: function (e) {
    this.setData({ title: e.detail.value })
  },

  onCreate: function () {
    var self = this
    var title = this.data.title.trim()

    if (!title) {
      wx.showToast({ title: '先写下你今天要做的事', icon: 'none' })
      return
    }
    if (this.data.submitting) {
      return
    }
    this.setData({ submitting: true })

    request
      .post('/api/v1/relations/invitations', { title: title })
      .then(function (data) {
        self.setData({ submitting: false, code: data.code, expiresAt: data.expiresAt })
      })
      .catch(function () {
        self.setData({ submitting: false })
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
