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

function syncWith(setTimeoutFn, clearTimeoutFn, onNotes) {
  return noteSync.createNoteSync({
    goalId: '100',
    onNotes: onNotes || function () {},
    setTimeout: setTimeoutFn,
    clearTimeout: clearTimeoutFn
  })
}

function countReads(requests) {
  return requests.filter(function (r) {
    return r.url.indexOf('/notes/read') > 0
  }).length
}

// 假定时器：记录每次调度的间隔，手动触发最早的那个。
function fakeClock() {
  const clock = {
    delays: [],
    jobs: [],
    nextId: 1,
    setTimeout: function (fn, delay) {
      const id = clock.nextId++
      clock.delays.push(delay)
      clock.jobs.push({ id: id, fn: fn })
      return id
    },
    clearTimeout: function (id) {
      clock.jobs = clock.jobs.filter(function (job) { return job.id !== id })
    },
    fireNext: function () {
      const job = clock.jobs.shift()
      if (job) {
        job.fn()
      }
    }
  }
  return clock
}

// 让 promise 链跑完：setImmediate 在微任务清空之后才执行。
function flush() {
  return new Promise(function (resolve) {
    setImmediate(resolve)
  })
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
  const noted = []
  let serverNotes = [note(1, true)]
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: serverNotes } })
  })

  const sync = syncWith(undefined, undefined, function (notes) { noted.push(notes) })
  sync.setNotes(serverNotes)

  return sync.markReadIfNeeded().then(function () {
    serverNotes = [note(1, true, '2026-11-27T21:05:00')]
    return sync.pollOnce()
  }).then(function () {
    assert.equal(requests.length, 1)
    assert.ok(requests[0].url.indexOf('/notes') > 0)
    assert.equal(sync.getNotes()[0].readAt, '2026-11-27T21:05:00')
    assert.equal(noted.length, 1)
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

test('留言同步：stop 之后在途的轮询回来也不再调度、不回调', async function () {
  const clock = fakeClock()
  let pending = null
  let noted = 0
  helpers.stubWx(function (options) {
    // 故意不响应：模拟 GET 还挂在网上
    pending = options
  })

  const sync = noteSync.createNoteSync({
    goalId: '100',
    onNotes: function () { noted += 1 },
    setTimeout: clock.setTimeout,
    clearTimeout: clock.clearTimeout
  })

  sync.start()
  clock.fireNext()
  assert.ok(pending, '定时器触发后应该发出 GET')

  sync.stop()
  pending.success({ data: { code: 0, data: [note(1, false)] } })
  await flush()

  assert.equal(noted, 0)
  assert.equal(clock.jobs.length, 0)
})

test('留言同步：连续失败按 3000 → 6000 → 12000 退避，成功后回到 3000', async function () {
  const clock = fakeClock()
  let mode = 'fail'
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/notes/read') > 0) {
      options.success({ data: { code: 0, data: null } })
      return
    }
    if (mode === 'fail') {
      options.fail(new Error('network'))
      return
    }
    options.success({ data: { code: 0, data: [] } })
  })

  const sync = noteSync.createNoteSync({
    goalId: '100',
    onNotes: function () {},
    setTimeout: clock.setTimeout,
    clearTimeout: clock.clearTimeout
  })

  sync.start()
  assert.deepEqual(clock.delays, [3000])

  clock.fireNext()
  await flush()
  assert.deepEqual(clock.delays, [3000, 6000])

  clock.fireNext()
  await flush()
  assert.deepEqual(clock.delays, [3000, 6000, 12000])

  mode = 'success'
  clock.fireNext()
  await flush()
  assert.deepEqual(clock.delays, [3000, 6000, 12000, 3000])

  sync.stop()
})

test('留言同步：数据没变化不回调，新增留言才回调', function () {
  helpers.stubWx(function () {})
  const calls = []
  const sync = noteSync.createNoteSync({
    goalId: '100',
    onNotes: function (notes) { calls.push(notes.length) }
  })
  sync.setNotes([note(1, true)])

  sync.merge([note(1, true)])
  assert.equal(calls.length, 0)

  sync.merge([note(1, true), note(2, false)])
  assert.equal(calls.length, 1)
  assert.equal(calls[0], 2)
})

test('留言同步：已读回执失败也不弹提示', function () {
  const state = helpers.stubWx(function (options) {
    if (options.url.indexOf('/notes/read') > 0) {
      options.fail(new Error('network'))
      return
    }
    options.success({ data: { code: 0, data: [] } })
  })
  const sync = syncWith()
  sync.setNotes([note(1, false)])

  return sync.markReadIfNeeded().then(function () {
    assert.equal(state.toast, null)
  })
})

test('留言同步：页面 mixin 只在可见时启动，onHide 停止', function () {
  const page = Object.assign({
    _visible: false,
    noteSync: {
      starts: 0,
      stops: 0,
      start: function () { this.starts += 1 },
      stop: function () { this.stops += 1 }
    }
  }, noteSync.mixin)

  page.startNoteSync()
  assert.equal(page.noteSync.starts, 0)

  page._visible = true
  page.startNoteSync()
  assert.equal(page.noteSync.starts, 1)

  page.onHide()
  assert.equal(page._visible, false)
  assert.equal(page.noteSync.stops, 1)

  page.startNoteSync()
  assert.equal(page.noteSync.starts, 1)
})

module.exports = cases
