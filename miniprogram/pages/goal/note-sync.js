// 目标留言的实时同步。
//
// 页面只负责把 notes 塞进 data；轮询、合并、已读回执都在这里，
// 避免 goal.js 继续膨胀，也方便脱离页面单测。
const config = require('../../config.js')
const request = require('../../utils/request.js')
const format = require('../../utils/format.js')

const BASE_INTERVAL = config.NOTE_POLL_INTERVAL_MS
const MAX_INTERVAL = 12000

function createNoteSync(options) {
  const goalId = options.goalId
  const baseInterval = options.interval || BASE_INTERVAL
  const onNotes = options.onNotes
  const setTimeoutFn = options.setTimeout || setTimeout
  const clearTimeoutFn = options.clearTimeout || clearTimeout

  let notes = []
  let timer = null
  let running = false
  let delay = baseInterval
  let readMarked = false
  let readRetryAt = 0
  let readRetryDelay = baseInterval

  function notesUrl(suffix) {
    return '/api/v1/goals/' + goalId + '/notes' + (suffix || '')
  }

  function schedule() {
    if (!running || !goalId) {
      return
    }
    timer = setTimeoutFn(function () {
      pollOnce().then(schedule)
    }, delay)
  }

  function start() {
    stop()
    running = true
    delay = baseInterval
    schedule()
  }

  function stop() {
    running = false
    if (timer) {
      clearTimeoutFn(timer)
      timer = null
    }
  }

  function pollOnce() {
    if (!goalId) {
      return Promise.resolve()
    }
    return request
      .get(notesUrl(), null, { silent: true })
      .then(function (incoming) {
        delay = baseInterval
        merge(incoming || [])
        return markReadIfNeeded()
      })
      .catch(function () {
        // 轮询失败不弹错；退避后继续
        delay = Math.min(delay * 2, MAX_INTERVAL)
      })
  }

  function merge(incoming) {
    const before = notes
    const byId = {}
    let hasNewOther = false

    before.forEach(function (note) {
      byId[note.id] = note
    })
    incoming.forEach(function (note) {
      if (!byId[note.id] && !note.mine) {
        hasNewOther = true
      }
      byId[note.id] = formatNote(note)
    })

    const merged = Object.keys(byId)
      .map(function (id) { return byId[id] })
      .sort(function (a, b) { return a.id - b.id })

    notes = merged
    if (hasNewOther) {
      readMarked = false
    }
    if (changed(before, merged) && onNotes) {
      onNotes(merged)
    }
    return merged
  }

  function mergeOne(note) {
    return merge([note])
  }

  function markReadIfNeeded() {
    if (readMarked) {
      return Promise.resolve()
    }
    if (!notes.some(function (note) { return !note.mine })) {
      readMarked = true
      return Promise.resolve()
    }
    if (readRetryAt && Date.now() < readRetryAt) {
      return Promise.resolve()
    }

    return request
      .post(notesUrl('/read'), {}, { silent: true })
      .then(function () {
        readMarked = true
        readRetryAt = 0
        readRetryDelay = baseInterval
      })
      .catch(function () {
        readMarked = false
        readRetryAt = Date.now() + readRetryDelay
        readRetryDelay = Math.min(readRetryDelay * 2, MAX_INTERVAL)
      })
  }

  function setNotes(next) {
    notes = (next || []).map(formatNote)
  }

  function getNotes() {
    return notes
  }

  function resetReadState() {
    readMarked = false
    readRetryAt = 0
    readRetryDelay = baseInterval
  }

  return {
    start: start,
    stop: stop,
    pollOnce: pollOnce,
    merge: merge,
    mergeOne: mergeOne,
    setNotes: setNotes,
    getNotes: getNotes,
    resetReadState: resetReadState,
    markReadIfNeeded: markReadIfNeeded
  }
}

function formatNote(note) {
  return Object.assign({}, note, { timeText: format.noteTimeLabel(note.createdAt) })
}

function changed(before, after) {
  if (before.length !== after.length) {
    return true
  }
  for (let i = 0; i < after.length; i++) {
    if (before[i].id !== after[i].id) {
      return true
    }
    if ((before[i].readAt || '') !== (after[i].readAt || '')) {
      return true
    }
    if (before[i].content !== after[i].content) {
      return true
    }
  }
  return false
}

// 页面 mixin：生命周期、可见性、定时器的接线都放这里，
// goal.js 只负责 onLoad 里初始化一次。
const mixin = {
  initNoteSync: function (goalId, onNotes) {
    this.noteSync = createNoteSync({ goalId: goalId, onNotes: onNotes })
  },

  startNoteSync: function () {
    if (this._visible && this.noteSync) {
      this.noteSync.start()
    }
  },

  stopNoteSync: function () {
    this._visible = false
    if (this.noteSync) {
      this.noteSync.stop()
    }
  },

  onHide: function () {
    this.stopNoteSync()
  },

  onUnload: function () {
    this.stopNoteSync()
  }
}

module.exports = {
  createNoteSync: createNoteSync,
  mixin: mixin
}
