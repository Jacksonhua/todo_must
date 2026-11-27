// 收件箱 tab 角标：待处理（未确认）+ 对方回应未读，合起来算。
const assert = require('node:assert/strict')
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

test('角标：待处理 + 对方回应合并成一个数字', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { pendingCount: 2, feedbackUnreadCount: 1 } } })
  })
  const badge = require('../utils/badge.js')

  return badge.refresh().then(function () {
    assert.equal(state.requestOptions.url.indexOf('/api/v1/events/badge') > 0, true)
    assert.equal(state.tabBadge.index, 1)
    assert.equal(state.tabBadge.text, '3')
  })
})

test('角标：没有待处理就移除角标', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { pendingCount: 0, feedbackUnreadCount: 0 } } })
  })
  const badge = require('../utils/badge.js')

  return badge.refresh().then(function () {
    assert.equal(state.tabBadgeRemoved.index, 1)
  })
})

test('角标：没登录不请求（不能触发静默登录）', function () {
  const state = helpers.stubWx(function () {
    throw new Error('没登录不该发请求')
  })
  const auth = require('../utils/auth.js')
  auth.clear()
  require('../utils/session.js').reset()

  const badge = require('../utils/badge.js')

  return badge.refresh().then(function () {
    assert.equal(state.requestOptions, null)
    assert.equal(state.tabBadgeRemoved.index, 1)
  })
})

module.exports = cases
