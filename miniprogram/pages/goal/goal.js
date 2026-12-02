const request = require('../../utils/request.js')
const format = require('../../utils/format.js')
const noteSync = require('./note-sync.js')
const checkinFlow = require('./checkin-flow.js')

Page(Object.assign({}, noteSync.mixin, checkinFlow.mixin, {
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
    // 固定输入栏离底部的距离 = 键盘高度；键盘收起时是 0
    keyboardHeight: 0,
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
    this._ticking = 0
    this._goingToCheckin = false
    this._checkinScheduled = false
    this._checkinTimer = null
    // 从打卡页跳过来：这条就是明天的目标，进来直接把标题编辑器打开，
    // 用户接着定明天的目标；只生效一次，之后正常浏览
    this._setNext = !!(query && query.setNext === '1')
    this.setData({ goalId: goalId })
    this.initNoteSync(goalId, function (notes) {
      // 页面已经隐藏/卸载时不要再 setData（小程序会告警，数据也没人看）
      if (self._visible) {
        self.setData({ notes: notes })
      }
    })
  },

  onShow: function () {
    this._goingToCheckin = false
    this._checkinScheduled = false
    if (this._checkinTimer) {
      clearTimeout(this._checkinTimer)
      this._checkinTimer = null
    }
    // 从别的页面回来时键盘一定已经收了，别让输入栏停在半空
    this.setData({ keyboardHeight: 0 })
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
        if (self._setNext) {
          self._setNext = false
          if (goal.canEditItems) {
            self.onEditTitle()
          }
        }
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

  /**
   * 键盘高度变化 → 把固定输入栏顶到键盘上方。
   *
   * <p>输入栏是 `position: fixed; bottom: 0` 的，键盘弹起时会被盖住。
   * `adjust-position=false` 关掉页面自动上推，这里自己跟随，发送按钮才永远可见。
   */
  onKeyboardHeight: function (e) {
    var height = (e && e.detail && e.detail.height) || 0
    if (height !== this.data.keyboardHeight) {
      this.setData({ keyboardHeight: height })
    }
  },

  /** 失焦兜底：个别机型不收 height=0 的事件，输入栏要能落回底部。 */
  onNoteBlur: function () {
    if (this.data.keyboardHeight !== 0) {
      this.setData({ keyboardHeight: 0 })
    }
  },

  onSendNote: function (e) {
    var self = this
    // 键盘右下角「发送」会带 e.detail.value；以它为准，避免最后一次 input 事件没到
    var fromConfirm = e && e.detail && typeof e.detail.value === 'string' ? e.detail.value : null
    var content = (fromConfirm === null ? this.data.draftNote : fromConfirm || '').trim()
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
  }
}))
