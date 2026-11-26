const request = require('../../utils/request.js')
const format = require('../../utils/format.js')
const noteSync = require('./note-sync.js')

Page(Object.assign({}, noteSync.mixin, {
  data: {
    goalId: '',
    loading: true,
    failed: false,
    goal: null,
    items: [],
    notes: [],
    // 清单编辑态
    editingItems: false,
    draftItems: [],
    savingItems: false,
    // WXML 表达式里不能写 &lt; / <，所以在 JS 里算好
    canAddItem: true,
    // 留言
    draftNote: '',
    sendingNote: false,
    // 改标题
    editingTitle: false,
    draftTitle: '',
    savingTitle: false,
    dueText: ''
  },

  onLoad: function (query) {
    var goalId = (query && query.goalId) || ''
    var self = this
    this._visible = false
    this.setData({ goalId: goalId })
    this.initNoteSync(goalId, function (notes) {
      // 页面已经隐藏/卸载时不要再 setData（小程序会告警，数据也没人看）
      if (self._visible) {
        self.setData({ notes: notes })
      }
    })
  },

  onShow: function () {
    this._visible = true
    this.load()
  },

  load: function () {
    var self = this
    if (!this.data.goalId) {
      this.setData({ loading: false, failed: true })
      return Promise.resolve()
    }
    this.noteSync.stop()
    return Promise.all([
      request.get('/api/v1/goals/' + this.data.goalId),
      request.get('/api/v1/goals/' + this.data.goalId + '/notes')
    ])
      .then(function (results) {
        // 请求途中页面被隐藏/卸载：不要再 setData（onNotes 回调也是同样的判断）
        if (!self._visible) {
          return
        }
        var goal = results[0]
        var notes = results[1] || []
        self.noteSync.setNotes(notes)
        self.setData({
          loading: false,
          failed: false,
          goal: goal,
          items: goal.items || [],
          notes: self.noteSync.getNotes(),
          dueText: goal.dueDate === format.todayKey() ? '今天到期' : format.dueLabel(goal.dueDate) + '到期'
        })
        // 先开轮询再打已读回执：慢的 /notes/read 不该拖住实时更新
        self.startNoteSync()
        return self.noteSync.markReadIfNeeded()
      })
      .catch(function () {
        self.setData({ loading: false, failed: true })
      })
  },

  onRetry: function () {
    this.setData({ loading: true, failed: false })
    this.load()
  },

  // ---------- 勾选 ----------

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

    return request
      .patch('/api/v1/goals/' + this.data.goalId + '/items/' + itemId, { done: true })
      .catch(function () {
        var restored = self.data.items.map(function (it) {
          return it.id === itemId ? Object.assign({}, it, { done: false }) : it
        })
        self.setData({ items: restored })
      })
  },

  // ---------- 编辑清单 ----------

  onEditItems: function () {
    var draft = (this.data.items || []).map(function (item) {
      return {
        id: item.id,
        title: item.title,
        important: item.important,
        urgent: item.urgent,
        repeatDaily: item.repeatDaily
      }
    })
    this.setData({
      editingItems: true,
      draftItems: draft,
      canAddItem: draft.length < 5
    })
  },

  onCancelItems: function () {
    this.setData({ editingItems: false, draftItems: [] })
  },

  onItemTitleInput: function (e) {
    var index = e.currentTarget.dataset.index
    var draft = this.data.draftItems.slice()
    draft[index] = Object.assign({}, draft[index], { title: e.detail.value })
    this.setData({ draftItems: draft })
  },

  onToggleFlag: function (e) {
    var index = e.currentTarget.dataset.index
    var field = e.currentTarget.dataset.field
    var draft = this.data.draftItems.slice()
    var next = Object.assign({}, draft[index])
    next[field] = !next[field]
    draft[index] = next
    this.setData({ draftItems: draft })
  },

  onAddItem: function () {
    if (!this.data.canAddItem) {
      wx.showToast({ title: '最多 5 项', icon: 'none' })
      return
    }
    var draft = this.data.draftItems.concat([
      { id: null, title: '', important: false, urgent: false, repeatDaily: false }
    ])
    this.setData({ draftItems: draft, canAddItem: draft.length < 5 })
  },

  onRemoveItem: function (e) {
    var index = e.currentTarget.dataset.index
    var draft = this.data.draftItems.slice()
    draft.splice(index, 1)
    this.setData({ draftItems: draft, canAddItem: draft.length < 5 })
  },

  onSaveItems: function () {
    var self = this
    var items = this.data.draftItems.filter(function (item) {
      return (item.title || '').trim()
    })
    if (items.length !== this.data.draftItems.length) {
      wx.showToast({ title: '有空白的项，删掉或填上', icon: 'none' })
      return
    }
    if (this.data.savingItems) {
      return
    }
    this.setData({ savingItems: true })

    request
      .put('/api/v1/goals/' + this.data.goalId + '/items', { items: items })
      .then(function (saved) {
        self.setData({
          savingItems: false,
          editingItems: false,
          draftItems: [],
          items: saved || []
        })
        wx.showToast({ title: '存好了', icon: 'success' })
      })
      .catch(function () {
        self.setData({ savingItems: false })
      })
  },

  // ---------- 改标题 ----------

  onEditTitle: function () {
    this.setData({ editingTitle: true, draftTitle: this.data.goal.title })
  },

  onTitleInput: function (e) {
    this.setData({ draftTitle: e.detail.value })
  },

  onCancelTitle: function () {
    this.setData({ editingTitle: false, draftTitle: '' })
  },

  onSaveTitle: function () {
    var self = this
    var title = (this.data.draftTitle || '').trim()
    if (!title) {
      wx.showToast({ title: '目标不能为空', icon: 'none' })
      return
    }
    if (this.data.savingTitle) {
      return
    }
    this.setData({ savingTitle: true })

    return request
      .post('/api/v1/goals/' + this.data.goalId + '/title', { title: title })
      .then(function () {
        self.setData({ savingTitle: false, editingTitle: false })
        self.load()
      })
      .catch(function () {
        self.setData({ savingTitle: false })
      })
  },

  // ---------- 留言 ----------

  onNoteInput: function (e) {
    this.setData({ draftNote: e.detail.value })
  },

  onSendNote: function () {
    var self = this
    var content = (this.data.draftNote || '').trim()
    if (!content) {
      return
    }
    if (this.data.sendingNote) {
      return
    }
    this.setData({ sendingNote: true })

    return request
      .post('/api/v1/goals/' + this.data.goalId + '/notes', { content: content })
      .then(function (note) {
        self.setData({
          sendingNote: false,
          draftNote: ''
        })
        self.noteSync.mergeOne(note)
      })
      .catch(function () {
        self.setData({ sendingNote: false })
      })
  },

  // ---------- 打卡 ----------

  onCheckIn: function () {
    var goal = this.data.goal
    if (!goal || !goal.canCheckIn) {
      return
    }
    wx.navigateTo({
      url:
        '/pages/checkin/checkin?goalId=' +
        goal.id +
        '&title=' +
        encodeURIComponent(goal.title) +
        '&dueDate=' +
        goal.dueDate
    })
  }
}))
