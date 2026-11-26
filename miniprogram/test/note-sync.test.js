// 目标留言同步器：轮询、合并、已读回执都在这里，不依赖页面。
const assert = require('node:assert/strict')
const helpers = require('./helpers.js')
const noteSync = require('../pages/goal/note-sync.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

function note(id, mine, readAt) {
  return {
    id: id,
    mine: mine,
    content: '留言' + id,
    createdAt: '2026-11-27T21:0' + id + ':05',
    readAt: readAt || null
  }
}

function syncWith(setTimeoutFn, clearTimeoutFn) {
  return noteSync.createNoteSync({
    goalId: '100',
    onNotes: function () {},
    setTimeout: setTimeoutFn,
    clearTimeout: clearTimeoutFn
  })
}

function countReads(requests) {
  return requests.filter(function (r) {
    return r.url.indexOf('/notes/read') > 0
  }).length
}

test('留言同步：按 id 合并、排序，并生成时间文案', function () {
  const sync = syncWith()
  sync.setNotes([note(2, true)])
  sync.merge([note(1, false), note(2, true)])

  assert.deepEqual(sync.getNotes().map(function (n) { return n.id }), [1, 2])
  assert.ok(sync.getNotes()[0].timeText)
})

test('留言同步：出现别人的新留言时标一次已读，之后不重复', function () {
  const requests = []
  let serverNotes = [note(1, true)]
  helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/notes/read') > 0) {
      options.success({ data: { code: 0, data: null } })
      return
    }
    options.success({ data: { code: 0, data: serverNotes } })
  })

  const sync = syncWith()
  sync.setNotes(serverNotes)
  sync.resetReadState()

  return sync.markReadIfNeeded().then(function () {
    serverNotes = [note(1, true), note(2, false)]
    return sync.pollOnce()
  }).then(function () {
    assert.equal(countReads(requests), 1)
    return sync.pollOnce()
  }).then(function () {
    assert.equal(countReads(requests), 1)
  })
})

test('留言同步：轮询会更新已有留言的 readAt', function () {
  const requests = []
  let serverNotes = [note(1, true)]
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: serverNotes } })
  })

  const sync = syncWith()
  sync.setNotes(serverNotes)
  sync.resetReadState()

  return sync.markReadIfNeeded().then(function () {
    serverNotes = [note(1, true, '2026-11-27T21:05:00')]
    return sync.pollOnce()
  }).then(function () {
    assert.equal(sync.getNotes()[0].readAt, '2026-11-27T21:05:00')
  })
})

test('留言同步：发送返回的留言按 id 去重', function () {
  const sync = syncWith()
  sync.setNotes([note(1, true)])
  sync.mergeOne(note(1, true))
  assert.equal(sync.getNotes().length, 1)

  sync.mergeOne(note(2, true))
  assert.equal(sync.getNotes().length, 2)
})

test('留言同步：轮询失败不弹提示、不抛错', function () {
  const state = helpers.stubWx(function (options) {
    options.fail(new Error('network'))
  })
  const sync = syncWith()

  return sync.pollOnce().then(function () {
    assert.equal(state.toast, null)
  })
})

test('留言同步：stop 之后不再调度', function () {
  let scheduled = null
  let cleared = 0
  const sync = syncWith(
    function (fn) {
      scheduled = fn
      return 1
    },
    function () {
      scheduled = null
      cleared += 1
    }
  )

  sync.start()
  assert.equal(typeof scheduled, 'function')
  sync.stop()
  assert.equal(scheduled, null)
  assert.equal(cleared, 1)
})

module.exports = cases
