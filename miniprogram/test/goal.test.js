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
    // 全勾完 = 今天做完了，打卡页不该再给「改期」
    assert.ok(state.navigateUrl.indexOf('allDone=1') > 0)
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
  // 还有没勾的项：改期仍然可用
  assert.ok(state.navigateUrl.indexOf('allDone=0') > 0)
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
  // 没有子项不算「都做完了」，改期仍然可用
  assert.ok(state.navigateUrl.indexOf('allDone=0') > 0)
})

test('目标详情：打卡后进明天那条，直接打开标题编辑器', function () {
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/notes') > 0) {
      options.success({ data: { code: 0, data: [] } })
      return
    }
    options.success({
      data: {
        code: 0,
        data: {
          id: 101,
          title: '背单词',
          dueDate: '2026-11-28',
          canEditItems: true,
          canCheckIn: false,
          items: []
        }
      }
    })
  })
  const p = page({})
  p.onLoad({ goalId: '101', setNext: '1' })
  p.onShow()

  return new Promise(function (resolve) {
    setTimeout(resolve, 10)
  }).then(function () {
    assert.equal(p.data.editingTitle, true, '进来就应该在改标题')
    assert.equal(p.data.draftTitle, '背单词')
    assert.equal(p._setNext, false, '只自动打开一次')
    p.stopNoteSync()
  })
})

test('目标详情：键盘弹起时输入栏抬高，失焦落回底部', function () {
  helpers.stubWx(function () {})
  const p = page({ goalId: '100' })

  p.onKeyboardHeight({ detail: { height: 320 } })
  assert.equal(p.data.keyboardHeight, 320)

  p.onNoteBlur()
  assert.equal(p.data.keyboardHeight, 0)
})

test('目标详情：键盘上的「发送」以输入框的实际内容为准', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({
      data: { code: 0, data: { id: 1, content: '手机上直接发', createdAt: '2026-11-14T10:00:00', mine: true } }
    })
  })
  const p = page({ goalId: '100', draftNote: '旧草稿', notes: [] })
  // onSendNote 会调同步器合并；这里只关心请求内容
  p.noteSync = { mergeOne: function () {} }

  return p.onSendNote({ detail: { value: '手机上直接发' } }).then(function () {
    assert.equal(requests[0].data.content, '手机上直接发')
    assert.equal(p.data.draftNote, '')
  })
})

test('目标详情：留言输入栏固定在底部，并自己跟随键盘', function () {
  const wxml = fs.readFileSync(path.join(__dirname, '..', 'pages/goal/goal.wxml'), 'utf8')

  assert.ok(wxml.indexOf('class="note-bar"') > 0, '输入栏应该是固定的 note-bar')
  assert.ok(
    wxml.indexOf('adjust-position="{{false}}"') > 0,
    '要自己跟随键盘，不能让页面再自动上推一次'
  )
  assert.ok(
    wxml.indexOf('bindkeyboardheightchange="onKeyboardHeight"') > 0,
    '必须监听键盘高度，否则发送按钮还是会被盖住'
  )
  assert.ok(wxml.indexOf('confirm-type="send"') > 0, '键盘右下角应该是「发送」')
  // textarea 在 position:fixed 区域里必须显式 fixed，否则部分机型位置会错
  assert.ok(/\sfixed[\s/>]/.test(wxml), 'fixed 区域里的 textarea 要加 fixed 属性')
  // 键盘上方那栏「完成」不要：去掉后靠键盘自身的收起键/点页面收起
  assert.ok(
    wxml.indexOf('show-confirm-bar="{{false}}"') > 0,
    '不要显示键盘上方的「完成」栏'
  )
})

test('目标详情：发送按钮是固定窄宽度，不用原生 button 的默认盒模型', function () {
  const css = fs.readFileSync(path.join(__dirname, '..', 'pages/goal/goal.wxss'), 'utf8')
  const start = css.indexOf('.note-send {')
  assert.ok(start >= 0, '缺少 .note-send 样式')
  const block = css.slice(start, css.indexOf('}', start))

  // flex: 0 0 固定宽度 —— 输入框吃剩余空间，按钮不能被撑满
  assert.ok(/flex:\s*0 0 \d+rpx/.test(block), '发送按钮要用 flex-basis 固定宽度')
  assert.ok(/width:\s*\d+rpx/.test(block), '发送按钮要有显式宽度')
})

module.exports = cases
