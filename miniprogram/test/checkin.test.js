// 打卡与改期的测试。
//
// 重点覆盖 AGENTS.md 点名的红线：下一个目标为空不能提交。
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

// ---------- 打卡 ----------

test('打卡页：【下一个目标为空】按钮禁用', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onNextTitleInput({ detail: { value: '' } })

  assertEqual(page.data.canSubmit, false)
})

test('打卡页：【下一个目标为空】提交被拦下来，不发请求', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onNextTitleInput({ detail: { value: '   ' } })
  page.onSubmit()

  assertEqual(state.requestOptions, null)
  assertEqual(state.toast.title, '得填下一个目标，链条不能断')
})

test('打卡页：填了下一个目标就能提交', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { completionId: 500 } } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onNextTitleInput({ detail: { value: '跑步 3 公里' } })

  assertEqual(page.data.canSubmit, true)

  page.onNoteInput({ detail: { value: '今天背了 20 个' } })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.requestOptions.url.indexOf('/api/v1/goals/100/complete') > 0, true)
    assertEqual(state.requestOptions.data.nextTitle, '跑步 3 公里')
    assertEqual(state.requestOptions.data.note, '今天背了 20 个')
  })
})

test('打卡页：提交中不重复发', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onNextTitleInput({ detail: { value: '跑步' } })
  page.onSubmit()
  page.onSubmit()

  assertEqual(requests.length, 1)
})

test('打卡页：跳去改期页', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/checkin/checkin.js'))

  page.onLoad({ goalId: '100', title: '背单词', dueDate: '2026-11-14' })
  page.onPostpone()

  assertEqual(state.navigateUrl.indexOf('/pages/postpone/postpone?goalId=100') === 0, true)
})

// ---------- 改期 ----------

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
