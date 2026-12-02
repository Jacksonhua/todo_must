// 打卡与改期的测试。
//
// 打卡页不再要求填「明天的目标」：没填就沿用当前标题，打卡后进明天那条目标。
const fs = require('fs')
const path = require('path')
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

// ---------- 打卡 ----------

test('打卡页：不再要求填明天的目标，只写心得也能提交', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { completionId: 500, nextGoal: { id: 101 } } } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onNoteInput({ detail: { value: '今天背了 20 个' } })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.requestOptions.url.indexOf('/api/v1/goals/100/complete') > 0, true)
    assertEqual(state.requestOptions.data.note, '今天背了 20 个')
    // 明天先沿用今天的标题 —— 后端的「链不可断」校验仍然成立
    assertEqual(state.requestOptions.data.nextTitle, '背单词')
  })
})

test('打卡页：打卡成功直接进明天那条目标', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { completionId: 500, nextGoal: { id: 101 } } } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page._redirectDelay = 0
  page.onSubmit()

  return new Promise(function (resolve) {
    setTimeout(resolve, 10)
  }).then(function () {
    // setNext=1：明天那条目标页打开标题编辑器，接着定明天的目标
    assertEqual(state.redirectUrl, '/pages/goal/goal?goalId=101&setNext=1')
  })
})

test('打卡页：模板里没有「明天的目标」输入框', function () {
  const wxml = fs.readFileSync(path.join(__dirname, '..', 'pages/checkin/checkin.wxml'), 'utf8')

  assertEqual(wxml.indexOf('明天的目标') < 0, true)
  assertEqual(wxml.indexOf('nextTitle') < 0, true)
})

test('打卡页：点完成时顺带申请日常授权，并把结果提交', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { completionId: 1, nextGoal: { id: 101 } } } })
  })
  state.subscribeResponder = function (options) {
    options.complete({ 'tmpl-daily': 'accept' })
  }

  const config = require('../config.js')
  const originalDaily = config.SUBSCRIBE_TEMPLATE_ID
  config.SUBSCRIBE_TEMPLATE_ID = 'tmpl-daily'

  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))
  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onSubmit()

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      const complete = requests.filter(function (r) {
        return r.url.indexOf('/complete') > 0
      })[0]
      assertEqual(state.subscribeOptions.tmplIds.length, 1)
      assertEqual(complete.data.grantedDaily, true)
      config.SUBSCRIBE_TEMPLATE_ID = originalDaily
    })
})

test('打卡页：提交中不重复发', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onSubmit()
  page.onSubmit()

  // 打卡先过一层订阅授权（Promise），请求晚一个 tick 才发
  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      assertEqual(requests.length, 1)
    })
})

test('打卡页：键盘弹起时底部按钮抬高，失焦落回', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onKeyboardHeight({ detail: { height: 320 } })
  assertEqual(page.data.keyboardHeight, 320)

  page.onInputBlur()
  assertEqual(page.data.keyboardHeight, 0)
})

test('打卡页：跳去改期页', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onPostpone()

  assertEqual(state.navigateUrl.indexOf('/pages/postpone/postpone?goalId=100') === 0, true)
})

test('打卡页：子项都勾完时不再给「改期」的出口', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14', allDone: '1' })
  assertEqual(page.data.allDone, true)

  page.onPostpone()
  assertEqual(state.navigateUrl, null)
})

test('打卡页：模板里的「推迟」按钮受 allDone 控制', function () {
  const wxml = fs.readFileSync(path.join(__dirname, '..', 'pages/checkin/checkin.wxml'), 'utf8')

  assertEqual(wxml.indexOf('wx:if="{{!allDone}}"') > 0, true)
})

// ---------- 改期 ----------

test('改期页：键盘弹起时底部按钮抬高，失焦落回', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))

  page.onKeyboardHeight({ detail: { height: 300 } })
  assertEqual(page.data.keyboardHeight, 300)

  page.onInputBlur()
  assertEqual(page.data.keyboardHeight, 0)
})

test('改期页：显示「改到明天」，没有日期选择器', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))

  page.onLoad({ goalId: '100', title: '背单词' })

  // 日期由服务端算，页面只显示；文案形如「11月15日」
  assertEqual(/^\d{1,2}月\d{1,2}日$/.test(page.data.tomorrowText), true)
  assertEqual(page.data.newTitle, '背单词')
  assertEqual(typeof page.onDateChange, 'undefined')
})

test('改期页：提交只带标题，不带日期', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: {} } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))

  page.onLoad({ goalId: '100', title: '背单词' })
  page.onTitleInput({ detail: { value: '挂号' } })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.requestOptions.url.indexOf('/api/v1/goals/100/postpone') > 0, true)
    assertEqual(state.requestOptions.data.newDueDate, undefined)
    assertEqual(state.requestOptions.data.title, '挂号')
  })
})

test('改期页：连续第 2 次推迟先弹确认，确认后才提交', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    if (options.method === 'GET') {
      options.success({ data: { code: 0, data: { consecutivePostpones: 1 } } })
      return
    }
    options.success({ data: { code: 0, data: {} } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))
  page.onLoad({ goalId: '100', title: '背单词' })

  function posts() {
    return requests.filter(function (r) {
      return r.method === 'POST'
    })
  }

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      page.onSubmit()

      // 弹了确认，还没提交
      assertEqual(state.modal.title, '今天会算缺卡')
      assertEqual(posts().length, 0)

      state.modal.success({ confirm: true })
      return Promise.resolve()
    })
    .then(function () {
      assertEqual(posts().length, 1)
    })
})

test('改期页：确认框点「再想想」→ 不提交', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    if (options.method === 'GET') {
      options.success({ data: { code: 0, data: { consecutivePostpones: 2 } } })
      return
    }
    options.success({ data: { code: 0, data: {} } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))
  page.onLoad({ goalId: '100', title: '背单词' })

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      page.onSubmit()
      state.modal.success({ confirm: false })

      assertEqual(requests.filter(function (r) {
        return r.method === 'POST'
      }).length, 0)
    })
})

test('改期页：标题留空 → 传空串（后端会沿用旧标题）', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: {} } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))

  page.onLoad({ goalId: '100', title: '背单词' })
  page.onTitleInput({ detail: { value: '  ' } })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.requestOptions.data.title, '')
  })
})

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
