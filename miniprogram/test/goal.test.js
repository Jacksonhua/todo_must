// 目标详情页：清单勾选是**单向**的 —— 勾上就是"做过了"，不能再取消。
//
// 用户原话：「可以选择完成子任务，但是完成后又可以取消，这个不合理」。
// 后端也会拒绝取消（40906），这里守住"UI 根本不发那个请求"。
const assert = require('node:assert/strict')
const fs = require('fs')
const path = require('path')
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

function page(data) {
  return helpers.instantiate(helpers.loadPage('../pages/goal/goal.js'), data)
}

function tickablePage(items) {
  // 这些用例只关心勾选本身，把 canCheckIn 关掉，避免触发自动跳打卡
  return page({
    goalId: '100',
    goal: { id: 100, canTickItems: true, canEditItems: true, canCheckIn: false },
    items: items
  })
}

function checkinPage(items, extra) {
  var p = page(Object.assign({
    goalId: '100',
    goal: {
      id: 100,
      title: '背单词',
      dueDate: '2026-11-27',
      canTickItems: true,
      canEditItems: true,
      canCheckIn: true
    },
    items: items
  }, extra || {}))
  p._visible = true
  p._checkinDelay = 0
  p._ticking = 0
  p._goingToCheckin = false
  p._checkinScheduled = false
  p._checkinTimer = null
  return p
}

test('目标详情：勾一项只提交 done=true', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { id: 500, done: true } } })
  })
  const p = tickablePage([{ id: 500, title: '背单词', done: false }])

  return p.onTick({ currentTarget: { dataset: { id: 500 } } }).then(function () {
    assert.equal(p.data.items[0].done, true)
    assert.equal(requests.length, 1)
    assert.equal(requests[0].method, 'PATCH')
    assert.ok(requests[0].url.indexOf('/goals/100/items/500') > 0)
    assert.deepEqual(requests[0].data, { done: true })
    // canCheckIn=false，勾完也不能自动跳
    assert.equal(state.toast, null)
    assert.equal(state.navigateUrl, null)
  })
})

test('目标详情：已完成的项再点不会发请求', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
  })
  const p = tickablePage([{ id: 500, title: '背单词', done: true }])

  p.onTick({ currentTarget: { dataset: { id: 500 } } })

  assert.equal(requests.length, 0)
  assert.equal(p.data.items[0].done, true)
})

test('目标详情：勾选失败回滚为未完成', function () {
  helpers.stubWx(function (options) {
    options.fail(new Error('network'))
  })
  const p = tickablePage([{ id: 500, title: '背单词', done: false }])

  return p.onTick({ currentTarget: { dataset: { id: 500 } } }).then(function () {
    assert.equal(p.data.items[0].done, false)
  })
})

test('目标详情：没到期 / 监督者点勾不发请求', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
  })
  const p = page({
    goalId: '100',
    goal: { id: 100, canTickItems: false },
    items: [{ id: 500, title: '背单词', done: false }]
  })

  p.onTick({ currentTarget: { dataset: { id: 500 } } })

  assert.equal(requests.length, 0)
})

test('目标详情：已完成的项在模板里不绑 onTick', function () {
  const wxml = fs.readFileSync(path.join(__dirname, '..', 'pages/goal/goal.wxml'), 'utf8')

  // 可点的勾选框只给"还没勾"的项
  assert.ok(
    wxml.indexOf('goal.canTickItems && !item.done') > 0,
    '可点击的勾选框必须排除已完成项，否则会出现"能取消"'
  )
})

test('目标详情：自己留言的气泡下面有未读/已读', function () {
  const wxml = fs.readFileSync(path.join(__dirname, '..', 'pages/goal/goal.wxml'), 'utf8')

  assert.ok(
    wxml.indexOf("item.readAt ? '已读' : '未读'") > 0,
    '自己发的留言必须显示未读/已读状态'
  )
  assert.ok(
    wxml.indexOf('wx:if="{{item.mine}}"') > 0,
    '已读/未读只在自己写的留言上显示，不能漏到对方的气泡'
  )
  assert.ok(wxml.indexOf('{{item.timeText}}') > 0, '留言必须显示格式化后的时间')
})

test('目标详情：勾完最后一项先提示再跳打卡页', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { id: 501, done: true } } })
  })
  const p = checkinPage([
    { id: 500, title: 'A', done: true },
    { id: 501, title: 'B', done: false }
  ])

  return p.onTick({ currentTarget: { dataset: { id: 501 } } }).then(function () {
    assert.equal(state.toast.title, '都勾完了，去打卡')
    assert.ok(p._checkinTimer, '应该已经安排跳转')
    return new Promise(function (resolve) {
      setTimeout(resolve, 10)
    })
  }).then(function () {
    assert.ok(
      state.navigateUrl.indexOf('/pages/checkin/checkin') === 0,
      '最后一项勾完应该进打卡页'
    )
    assert.ok(state.navigateUrl.indexOf('goalId=100') > 0)
  })
})

test('目标详情：只勾一部分不跳打卡页', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { id: 500, done: true } } })
  })
  const p = checkinPage([
    { id: 500, title: 'A', done: false },
    { id: 501, title: 'B', done: false }
  ])

  return p.onTick({ currentTarget: { dataset: { id: 500 } } }).then(function () {
    assert.equal(state.toast, null)
    assert.equal(state.navigateUrl, null)
    assert.equal(p._checkinScheduled, false)
  })
})

test('目标详情：勾选失败不跳打卡页', function () {
  const state = helpers.stubWx(function (options) {
    options.fail(new Error('network'))
  })
  const p = checkinPage([{ id: 500, title: 'A', done: false }])

  return p.onTick({ currentTarget: { dataset: { id: 500 } } }).then(function () {
    assert.equal(p.data.items[0].done, false)
    assert.equal(state.navigateUrl, null)
    assert.equal(p._checkinScheduled, false)
  })
})

test('目标详情：有未勾项时去打卡先确认', function () {
  const state = helpers.stubWx(function () {})
  const p = checkinPage([
    { id: 500, title: 'A', done: true },
    { id: 501, title: 'B', done: false }
  ])

  p.onCheckIn()

  assert.equal(state.navigateUrl, null)
  assert.equal(state.modal.title, '确定现在打卡？')
  assert.equal(state.modal.content, '还有 1 项没完成，打卡后它们不会自动完成。')
  assert.equal(state.modal.cancelText, '回去勾')
  assert.equal(state.modal.confirmText, '确定打卡')

  state.modal.success({ confirm: false })
  assert.equal(state.navigateUrl, null)

  p.onCheckIn()
  state.modal.success({ confirm: true })
  assert.ok(state.navigateUrl.indexOf('/pages/checkin/checkin') === 0)
})

test('目标详情：全部勾完点去打卡直接跳', function () {
  const state = helpers.stubWx(function () {})
  const p = checkinPage([{ id: 500, title: 'A', done: true }])

  p.onCheckIn()

  assert.equal(state.modal, null)
  assert.ok(state.navigateUrl.indexOf('/pages/checkin/checkin') === 0)
})

test('目标详情：没有子项点去打卡直接跳', function () {
  const state = helpers.stubWx(function () {})
  const p = checkinPage([])

  p.onCheckIn()

  assert.equal(state.modal, null)
  assert.ok(state.navigateUrl.indexOf('/pages/checkin/checkin') === 0)
})

module.exports = cases
