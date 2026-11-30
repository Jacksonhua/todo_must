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

  // 订阅授权是一层 Promise（没配模板时立刻 resolve），所以要多等一个 tick 才发出请求
  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      assertEqual(state.requestOptions.url.indexOf('/api/v1/relations/invitations') > 0, true)
    assertEqual(state.requestOptions.method, 'POST')
    assertEqual(state.requestOptions.data.title, '背单词')
    assertEqual(page.data.code, 'abc123')
  })
})

test('邀请页：一次点击申请两个模板，两个授权一起提交', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: { code: 'abc123', expiresAt: '2026-11-21T10:00:00' } } })
  })
  // 用户只勾了日常，没勾断卡
  state.subscribeResponder = function (options) {
    options.complete({ 'tmpl-daily': 'accept', 'tmpl-break': 'reject' })
  }

  const config = require('../config.js')
  const originalDaily = config.SUBSCRIBE_TEMPLATE_DAILY_ID
  const originalBreak = config.SUBSCRIBE_TEMPLATE_BREAK_ID
  config.SUBSCRIBE_TEMPLATE_DAILY_ID = 'tmpl-daily'
  config.SUBSCRIBE_TEMPLATE_BREAK_ID = 'tmpl-break'

  const page = helpers.instantiate(helpers.loadPage('../pages/invite/invite.js'))
  page.setData({ title: '背单词' })
  page.onCreate()

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      assertEqual(state.subscribeOptions.tmplIds.length, 2)
      assertEqual(state.subscribeOptions.tmplIds[1], 'tmpl-break')
      assertEqual(state.requestOptions.data.grantedDaily, true)
      assertEqual(state.requestOptions.data.grantedBreak, false)
      config.SUBSCRIBE_TEMPLATE_DAILY_ID = originalDaily
      config.SUBSCRIBE_TEMPLATE_BREAK_ID = originalBreak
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

test('接受页：没登录也不跳走 —— 请求层会自动登录后再发', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      options.success({ data: { code: 0, data: { token: 'auto-token', userId: 9 } } })
    } else {
      options.success({
        data: {
          code: 0,
          data: { nickname: '小明', goalTitle: '背单词', expiresAt: '2026-11-30T00:00:00' }
        }
      })
    }
  })
  const auth = require('../utils/auth.js')
  auth.clear()

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  return page.onLoad({ code: 'abc123' }).then(function () {
    // 没有登录页了：先自动登录，再拿邀请码
    assertEqual(requests[0].url.indexOf('/api/v1/auth/login') > 0, true)
    assertEqual(state.reLaunchUrl, null)
    assertEqual(auth.get(), 'auto-token')
    assertEqual(page.data.nickname, '小明')
  })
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
  const original = config.SUBSCRIBE_TEMPLATE_DAILY_ID
  config.SUBSCRIBE_TEMPLATE_DAILY_ID = 'tmpl-1'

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
      // 接受请求带上了 grantedDaily=true
      const accept = requests.filter(function (r) {
        return r.url.indexOf('/accept') > 0
      })[0]
      assertEqual(accept !== undefined, true)
      assertEqual(accept.data.grantedDaily, true)
      config.SUBSCRIBE_TEMPLATE_DAILY_ID = original
    })
})

test('接受页：一次点击申请两个模板，两个 granted 分开提交', function () {
  const auth = require('../utils/auth.js')
  auth.save('token-abc')
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { relation: { supervisedId: 7, supervisorId: 9 } } } })
  })
  // 用户只勾了日常，没勾断卡 —— 两个额度必须分开算
  state.subscribeResponder = function (options) {
    options.complete({ 'tmpl-daily': 'accept', 'tmpl-break': 'reject' })
  }

  const config = require('../config.js')
  const originalDaily = config.SUBSCRIBE_TEMPLATE_DAILY_ID
  const originalBreak = config.SUBSCRIBE_TEMPLATE_BREAK_ID
  config.SUBSCRIBE_TEMPLATE_DAILY_ID = 'tmpl-daily'
  config.SUBSCRIBE_TEMPLATE_BREAK_ID = 'tmpl-break'

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  page.setData({ code: 'abc123' })
  page.onAccept()

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      assertEqual(state.subscribeOptions.tmplIds.length, 2)
      assertEqual(state.subscribeOptions.tmplIds[1], 'tmpl-break')

      const accept = requests.filter(function (r) {
        return r.url.indexOf('/accept') > 0
      })[0]
      assertEqual(accept.data.grantedDaily, true)
      assertEqual(accept.data.grantedBreak, false)
      config.SUBSCRIBE_TEMPLATE_DAILY_ID = originalDaily
      config.SUBSCRIBE_TEMPLATE_BREAK_ID = originalBreak
    })
})

test('接受页：用户拒绝授权 → 仍然建立关系，grantedDaily=false', function () {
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
  const original = config.SUBSCRIBE_TEMPLATE_DAILY_ID
  config.SUBSCRIBE_TEMPLATE_DAILY_ID = 'tmpl-1'

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  page.setData({ code: 'abc123' })
  page.onAccept()

  return Promise.resolve().then(function () {
    const accept = requests.filter(function (r) {
      return r.url.indexOf('/accept') > 0
    })[0]
    assertEqual(accept.data.grantedDaily, false)
    config.SUBSCRIBE_TEMPLATE_DAILY_ID = original
  })
})

test('接受页：已经加入过 → 直接回首页，不再提交接受', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({
      data: {
        code: 0,
        data: { nickname: '小明', goalTitle: '背单词', joined: true }
      }
    })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  return page.onLoad({ code: 'abc123' }).then(function () {
    assertEqual(state.switchTabUrl, '/pages/index/index')
    assertEqual(state.toast.title, '你们已经在互相监督了')
    const accept = requests.filter(function (r) {
      return r.url.indexOf('/accept') > 0
    })
    assertEqual(accept.length, 0)
  })
})

test('接受页：关系已结束 → 落地页给出明确提示，不显示空白卡片', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 40907, message: 'invitation relation ended' } })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  return page.onLoad({ code: 'abc123' }).then(function () {
    assertEqual(page.data.loading, false)
    assertEqual(page.data.errorText, '这段关系已经结束了，让 TA 重新生成邀请码')
    assertEqual(state.toast, null)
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
  const original = config.SUBSCRIBE_TEMPLATE_DAILY_ID
  config.SUBSCRIBE_TEMPLATE_DAILY_ID = ''

  const page = helpers.instantiate(helpers.loadPage('../pages/accept/accept.js'))
  page.setData({ code: 'abc123' })
  page.onAccept()

  return Promise.resolve().then(function () {
    assertEqual(state.subscribeOptions, null)
    const accept = requests.filter(function (r) {
      return r.url.indexOf('/accept') > 0
    })[0]
    assertEqual(accept.data.grantedDaily, false)
    // 接受成功后要给提示并回首页（曾经因为 PENDING_KEY 未定义，整段 then 抛错被吞掉）
    assertEqual(state.toast.title, '关系已建立')
    config.SUBSCRIBE_TEMPLATE_DAILY_ID = original
  })
})

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
