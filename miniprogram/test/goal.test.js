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
  return page({
    goalId: '100',
    goal: { id: 100, canTickItems: true, canEditItems: true, canCheckIn: true },
    items: items
  })
}

test('目标详情：勾一项只提交 done=true', function () {
  const requests = []
  helpers.stubWx(function (options) {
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

module.exports = cases
