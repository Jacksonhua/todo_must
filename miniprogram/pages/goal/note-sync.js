// 目标留言的实时同步。
//
// 页面只负责把 notes 塞进 data；轮询、合并、已读回执都在这里，
// 避免 goal.js 继续膨胀，也方便脱离页面单测。
const config = require('../../config.js')
const request = require('../../utils/request.js')
const format = require('../../utils/format.js')

// 配置缺失时退回 3s/12s：baseInterval 为 0 会退化成 0ms 的请求风暴。
const BASE_INTERVAL = config.NOTE_POLL_INTERVAL_MS || 3000
const MAX_INTERVAL = config.NOTE_POLL_MAX_INTERVAL_MS || 12000

/**
 * 同步器的全部可变状态。
 *
 * <p>`generation` 是"这一轮轮询还有效吗"的令牌：`stop()` 让它 +1，
 * 已经飞出去的请求回来时就能发现自己是上一轮的，不再合并数据、不再续定时器。
 */
function createState(options) {
  const baseInterval = options.interval || BASE_INTERVAL || 3000
  return {
    goalId: options.goalId,
    baseInterval: baseInterval,
    onNotes: options.onNotes,
    setTimeout: options.setTimeout || setTimeout,
    clearTimeout: options.clearTimeout || clearTimeout,
    notes: [],
    timer: null,
    running: false,
    delay: baseInterval,
    readMarked: false,
    readRetryAt: 0,
    readRetryDelay: baseInterval,
    generation: 0
  }
}

function notesUrl(goalId, suffix) {
  return '/api/v1/goals/' + goalId + '/notes' + (suffix || '')
}

function formatNote(note) {
  return Object.assign({}, note, { timeText: format.noteTimeLabel(note.createdAt) })
}

function sortById(byId) {
  return Object.keys(byId)
    .map(function (id) { return byId[id] })
    .sort(function (a, b) { return a.id - b.id })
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

/** 定时器：只碰 `state.timer` / `state.generation`，轮询动作由外部注入。 */
function createScheduler(state, pollOnce) {
  function schedule() {
    if (!state.running || !state.goalId) {
      return
    }
    const gen = state.generation
    state.timer = state.setTimeout(function () {
      state.timer = null
      pollOnce(gen).then(function () {
        if (state.running && gen === state.generation) {
          schedule()
        }
      })
    }, state.delay)
  }

  function start() {
    stop()
    state.running = true
    state.delay = state.baseInterval
    schedule()
  }

  function stop() {
    state.running = false
    state.generation += 1
    if (state.timer) {
      state.clearTimeout(state.timer)
      state.timer = null
    }
  }

  return { start: start, stop: stop }
}

/** 已读回执：同一批未读只打一次，失败按退避重试。 */
function createReadReceipt(state) {
  function markReadIfNeeded() {
    if (state.readMarked) {
      return Promise.resolve()
    }
    if (!state.notes.some(function (note) { return !note.mine && !note.readAt })) {
      state.readMarked = true
      return Promise.resolve()
    }
    if (state.readRetryAt && Date.now() < state.readRetryAt) {
      return Promise.resolve()
    }
    return request
      .post(notesUrl(state.goalId, '/read'), {}, { silent: true })
      .then(function () {
        state.readMarked = true
        state.readRetryAt = 0
        state.readRetryDelay = state.baseInterval
      })
      .catch(function () {
        state.readMarked = false
        state.readRetryAt = Date.now() + state.readRetryDelay
        state.readRetryDelay = Math.min(state.readRetryDelay * 2, MAX_INTERVAL)
      })
  }

  function resetReadState() {
    state.readMarked = false
    state.readRetryAt = 0
    state.readRetryDelay = state.baseInterval
  }

  return { markReadIfNeeded: markReadIfNeeded, resetReadState: resetReadState }
}

/** 合并：按 id 去重排序；内容没变就不回调页面。 */
function createMerger(state, resetReadState) {
  function merge(incoming) {
    const before = state.notes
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

    const merged = sortById(byId)
    state.notes = merged
    if (hasNewOther) {
      // 只清标记：已读回执的退避时间刻意保留，新留言不该打乱退避节奏。
      state.readMarked = false
    }
    if (changed(before, merged) && state.onNotes) {
      state.onNotes(merged)
    }
    return merged
  }

  function mergeOne(note) {
    return merge([note])
  }

  // 整批替换（页面初次加载）等于重新判断已读，所以这里顺带重置。
  function setNotes(next) {
    state.notes = (next || []).map(formatNote)
    resetReadState()
  }

  function getNotes() {
    return state.notes
  }

  return { merge: merge, mergeOne: mergeOne, setNotes: setNotes, getNotes: getNotes }
}

/** 轮询一次：失败只调大间隔，成功就回到基准间隔。 */
function createPoller(state, merger, receipt) {
  function pollOnce(gen) {
    const generation = gen === undefined ? state.generation : gen
    if (!state.goalId) {
      return Promise.resolve()
    }
    return request
      .get(notesUrl(state.goalId), null, { silent: true })
      .then(function (incoming) {
        if (generation !== state.generation) {
          return
        }
        state.delay = state.baseInterval
        merger.merge(incoming || [])
        return receipt.markReadIfNeeded()
      })
      .catch(function () {
        // 轮询失败不弹错；退避后继续
        if (generation !== state.generation) {
          return
        }
        state.delay = Math.min(state.delay * 2, MAX_INTERVAL)
      })
  }

  return pollOnce
}

function createNoteSync(options) {
  const state = createState(options)
  const receipt = createReadReceipt(state)
  const merger = createMerger(state, receipt.resetReadState)
  const pollOnce = createPoller(state, merger, receipt)
  const scheduler = createScheduler(state, pollOnce)

  return {
    start: scheduler.start,
    stop: scheduler.stop,
    pollOnce: pollOnce,
    merge: merger.merge,
    mergeOne: merger.mergeOne,
    setNotes: merger.setNotes,
    getNotes: merger.getNotes,
    resetReadState: receipt.resetReadState,
    markReadIfNeeded: receipt.markReadIfNeeded
  }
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
