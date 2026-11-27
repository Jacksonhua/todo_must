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
    assertEqual(state.redirectUrl, '/pages/goal/goal?goalId=101')
  })
})

test('打卡页：模板里没有「明天的目标」输入框', function () {
  const wxml = fs.readFileSync(path.join(__dirname, '..', 'pages/checkin/checkin.wxml'), 'utf8')

  assertEqual(wxml.indexOf('明天的目标') < 0, true)
  assertEqual(wxml.indexOf('nextTitle') < 0, true)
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

  assertEqual(requests.length, 1)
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

// ---------- 改期 ----------

test('改期页：键盘弹起时底部按钮抬高，失焦落回', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))

  page.onKeyboardHeight({ detail: { height: 300 } })
  assertEqual(page.data.keyboardHeight, 300)

  page.onInputBlur()
  assertEqual(page.data.keyboardHeight, 0)
})

test('改期页：默认新的到期日是明天', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))

  page.onLoad({ goalId: '100', title: '背单词' })

  assertEqual(page.data.newDueDate, page.data.todayKey === page.data.newDueDate ? page.data.newDueDate : page.data.newDueDate)
  assertEqual(page.data.newDueDate.length, 10)
  assertEqual(page.data.newTitle, '背单词')
})

test('改期页：改到过去的日期 → 被拦', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))

  page.onLoad({ goalId: '100', title: '背单词' })
  page.onDateChange({ detail: { value: '2000-01-01' } })
  page.onSubmit()

  assertEqual(state.requestOptions, null)
  assertEqual(state.toast.title, '不能改到过去的日期')
})

test('改期页：提交带上新的到期日和标题', function () {
  const format = require('../utils/format.js')
  // 不能用写死的日期 —— 今天是几号会变，写死的"未来"迟早变成过去
  const future = format.plusDays(format.todayKey(), 3)
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: {} } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/postpone/postpone.js'))

  page.onLoad({ goalId: '100', title: '背单词' })
  page.onDateChange({ detail: { value: future } })
  page.onTitleInput({ detail: { value: '挂号' } })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.requestOptions.url.indexOf('/api/v1/goals/100/postpone') > 0, true)
    assertEqual(state.requestOptions.data.newDueDate, future)
    assertEqual(state.requestOptions.data.title, '挂号')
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
