// 邀请与接受邀请的测试。
//
// 重点覆盖 AGENTS.md 点名的红线：接受邀请页的「一次点击同时拉起订阅弹窗」。
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

// ---------- 邀请生成 ----------

test('邀请页：生成邀请码带上目标标题', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { code: 'abc123', expiresAt: '2026-11-21T10:00:00' } } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/invite/invite.js'))

  page.setData({ title: '背单词' })
  page.onCreate()

  return Promise.resolve().then(function () {
    assertEqual(state.requestOptions.url.indexOf('/api/v1/relations/invitations') > 0, true)
    assertEqual(state.requestOptions.method, 'POST')
    assertEqual(state.requestOptions.data.title, '背单词')
    assertEqual(page.data.code, 'abc123')
  })
})

test('邀请页：目标为空就不发请求', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/invite/invite.js'))

  page.setData({ title: '   ' })
  page.onCreate()

  assertEqual(state.requestOptions, null)
  assertEqual(state.toast.title, '先写下你今天要做的事')
})

test('邀请页：分享路径带上邀请码', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/invite/invite.js'))
  page.setData({ code: 'abc123' })

  const share = page.onShareAppMessage()

  assertEqual(share.path, '/pages/accept/accept?code=abc123')
})

// ---------- 接受邀请 ----------

test('接受页：没登录就存下邀请码去登录页', function () {
  const auth = require('../utils/auth.js')
  auth.clear()
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))

  page.onLoad({ code: 'abc123' })

  assertEqual(state.reLaunchUrl, '/pages/login/login')
  assertEqual(state.storage.pendingInviteCode, 'abc123')
})

test('接受页：【一次点击】同时拉起订阅弹窗并带上授权结果提交', function () {
  const auth = require('../utils/auth.js')
  auth.save('token-abc')
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { relation: { supervisedId: 7, supervisorId: 9 } } } })
  })
  state.subscribeResponder = function (options) {
    options.complete({ 'tmpl-1': 'accept' })
  }

  const config = require('../config.js')
  const original = config.SUBSCRIBE_TEMPLATE_ID
  config.SUBSCRIBE_TEMPLATE_ID = 'tmpl-1'

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  page.setData({ code: 'abc123' })
  page.onAccept()

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      // 弹窗被调起了，模板 id 正确
      assertEqual(state.subscribeOptions !== null, true)
      assertEqual(state.subscribeOptions.tmplIds[0], 'tmpl-1')
      // 接受请求带上了 granted=true
      const accept = requests.filter(function (r) {
        return r.url.indexOf('/accept') > 0
      })[0]
      assertEqual(accept !== undefined, true)
      assertEqual(accept.data.granted, true)
      config.SUBSCRIBE_TEMPLATE_ID = original
    })
})

test('接受页：用户拒绝授权 → 仍然建立关系，granted=false', function () {
  const auth = require('../utils/auth.js')
  auth.save('token-abc')
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: {} } })
  })
  state.subscribeResponder = function (options) {
    options.complete({ 'tmpl-1': 'reject' })
  }

  const config = require('../config.js')
  const original = config.SUBSCRIBE_TEMPLATE_ID
  config.SUBSCRIBE_TEMPLATE_ID = 'tmpl-1'

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  page.setData({ code: 'abc123' })
  page.onAccept()

  return Promise.resolve().then(function () {
    const accept = requests.filter(function (r) {
      return r.url.indexOf('/accept') > 0
    })[0]
    assertEqual(accept.data.granted, false)
    config.SUBSCRIBE_TEMPLATE_ID = original
  })
})

test('接受页：没配模板 id 时跳过订阅弹窗，直接建立关系', function () {
  const auth = require('../utils/auth.js')
  auth.save('token-abc')
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: {} } })
  })

  const config = require('../config.js')
  const original = config.SUBSCRIBE_TEMPLATE_ID
  config.SUBSCRIBE_TEMPLATE_ID = ''

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  page.setData({ code: 'abc123' })
  page.onAccept()

  return Promise.resolve().then(function () {
    assertEqual(state.subscribeOptions, null)
    const accept = requests.filter(function (r) {
      return r.url.indexOf('/accept') > 0
    })[0]
    assertEqual(accept.data.granted, false)
    config.SUBSCRIBE_TEMPLATE_ID = original
  })
})

// ---------- 登录后回到邀请 ----------

test('登录页：登录前有待接受的邀请码 → 登录完回到邀请页', function () {
  const state = helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      options.success({ data: { code: 0, data: { token: 'new-token', userId: 9 } } })
    }
  })
  state.storage.pendingInviteCode = 'abc123'

  const page = helpers.instantiate(helpers.loadPage('../pages/login/login.js'))
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.reLaunchUrl, '/pages/accept/accept?code=abc123')
    assertEqual(state.storage.pendingInviteCode, undefined)
  })
})

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
