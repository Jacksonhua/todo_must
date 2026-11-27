// 前端测试。
//
// 原生小程序没有构建步骤，所以**不引入任何 npm 依赖** —— 用 Node 自带的
// node:assert 写一个极小的测试器。运行：node miniprogram/test/index.js
//
// 覆盖 AGENTS.md 要求的"统一请求的错误分支"，以及纯逻辑工具（日期格式化、错误码文案）。
const assert = require('node:assert/strict')
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

/** 装一个 wx 桩，让 utils 里的模块能跑起来。 */
function stubWx(responder) {
  return helpers.stubWx(responder)
}

// ---------- 统一请求封装 ----------
test('请求成功时 resolve 业务 data', function () {
  const request = require('../utils/request.js')
  const state = stubWx(function (options) {
    options.success({ data: { code: 0, message: 'ok', data: { userId: 7 } } })
  })

  return request.get('/api/v1/me/relations').then(function (data) {
    assert.deepEqual(data, { userId: 7 })
    assert.ok(state.requestOptions.url.indexOf('/api/v1/me/relations') > 0)
    assert.equal(state.requestOptions.method, 'GET')
  })
})

test('请求带上登录态的 token', function () {
  const request = require('../utils/request.js')
  const auth = require('../utils/auth.js')
  const state = stubWx(function (options) {
    options.success({ data: { code: 0, data: null } })
  })
  auth.save('token-abc')

  return request.post('/api/v1/goals/1/complete', {}).then(function () {
    assert.equal(state.requestOptions.header.Authorization, 'Bearer token-abc')
    assert.equal(state.requestOptions.method, 'POST')
    auth.clear()
  })
})

test('业务错误：reject 并弹出【面向用户】的文案', function () {
  const request = require('../utils/request.js')
  const state = stubWx(function (options) {
    options.success({ data: { code: 42201, message: '打卡必须带下一个目标' } })
  })

  return request.post('/api/v1/goals/1/complete', {}).then(
    function () {
      throw new Error('应该 reject')
    },
    function (body) {
      assert.equal(body.code, 42201)
      // 用的是前端维护的文案，不是后端那句开发者文案
      assert.equal(state.toast.title, '得填下一个目标，链条不能断')
    }
  )
})

test('令牌失效：自动重登并重放请求，不再跳登录页', function () {
  const request = require('../utils/request.js')
  const auth = require('../utils/auth.js')
  let calls = 0
  const state = stubWx(function (options) {
    calls += 1
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      options.success({ data: { code: 0, data: { token: 'fresh-token', userId: 7 } } })
      return
    }
    if (calls === 1) {
      options.success({ data: { code: 40101, message: '登录状态已失效' } })
      return
    }
    options.success({ data: { code: 0, data: { ok: true } } })
  })
  auth.save('expired-token')

  return request.get('/api/v1/me/relations').then(function (data) {
    // 用户什么都不用做：重新登录 + 重放那次请求
    assert.equal(data.ok, true)
    assert.equal(auth.get(), 'fresh-token')
    assert.equal(state.reLaunchUrl, null)
  })
})

test('网络失败：reject 并提示', function () {
  const request = require('../utils/request.js')
  const state = stubWx(function (options) {
    options.fail(new Error('network error'))
  })

  return request.get('/api/v1/me/relations').then(
    function () {
      throw new Error('应该 reject')
    },
    function () {
      assert.equal(state.toast.title, '网络好像不太通')
    }
  )
})

test('silent 模式不弹提示', function () {
  const request = require('../utils/request.js')
  const state = stubWx(function (options) {
    options.success({ data: { code: 40001, message: '参数缺失' } })
  })

  return request.get('/api/v1/me/relations', null, { silent: true }).then(
    function () {
      throw new Error('应该 reject')
    },
    function () {
      assert.equal(state.toast, null)
    }
  )
})

// ---------- 错误码文案 ----------

test('错误码映射到面向用户的文案', function () {
  const errors = require('../utils/errors.js')

  assert.equal(errors.messageOf(40002), '内容太长了')
  assert.equal(errors.messageOf(42901), '操作太快了，歇一下再试')
  assert.equal(errors.messageOf(99999), '操作失败，再试一次')
})

// ---------- 日期格式化 ----------

test('到期日渲染成今天/明天/具体日期', function () {
  const format = require('../utils/format.js')
  const today = format.todayKey()

  assert.equal(format.dueLabel(today), '今天')
  assert.equal(format.dueLabel(format.plusDays(today, 1)), '明天')
  assert.equal(format.dueLabel('2026-12-25'), '12月25日')
  assert.equal(format.dueLabel(null), '')
})

test('打卡间隔的文案', function () {
  const format = require('../utils/format.js')

  assert.equal(format.daysSinceText(null), '还没打过卡')
  assert.equal(format.daysSinceText(0), '今天打过卡')
  assert.equal(format.daysSinceText(3), '已经 3 天没打卡')
})

test('时间戳截取成月-日 时:分', function () {
  const format = require('../utils/format.js')

  assert.equal(format.timeLabel('2026-11-14T21:03:00'), '11-14 21:03')
  assert.equal(format.timeLabel(null), '')
})

test('留言时间：当天带秒，跨天带月日', function () {
  const format = require('../utils/format.js')
  const now = new Date(2026, 10, 27, 22, 0, 0)

  assert.equal(format.noteTimeLabel('2026-11-27T21:03:05', now), '21:03:05')
  assert.equal(format.noteTimeLabel('2026-11-26T21:03:05', now), '11-26 21:03:05')
  assert.equal(format.noteTimeLabel(null), '')
})

// ---------- 跑起来 ----------

// 页面逻辑的用例从另一个文件进来（页面模块在 require 时会调用全局 Page()）
require('./pages.test.js').forEach(function (item) {
  cases.push(item)
})
require('./invite.test.js').forEach(function (item) {
  cases.push(item)
})
require('./avatar.test.js').forEach(function (item) {
  cases.push(item)
})
require('./checkin.test.js').forEach(function (item) {
  cases.push(item)
})
require('./goal.test.js').forEach(function (item) {
  cases.push(item)
})
require('./badge.test.js').forEach(function (item) {
  cases.push(item)
})
require('./note-sync.test.js').forEach(function (item) {
  cases.push(item)
})
require('./inbox.test.js').forEach(function (item) {
  cases.push(item)
})
require('./profile.test.js').forEach(function (item) {
  cases.push(item)
})
require('./style.test.js').forEach(function (item) {
  cases.push(item)
})

async function main() {
  let failed = 0
  for (const item of cases) {
    try {
      await item.fn()
      console.log('  ok   ' + item.name)
    } catch (err) {
      failed++
      console.log('  FAIL ' + item.name)
      console.log('       ' + (err && err.message ? err.message : err))
    }
  }
  console.log('\n' + (cases.length - failed) + '/' + cases.length + ' 通过')
  process.exit(failed === 0 ? 0 : 1)
}

main()
