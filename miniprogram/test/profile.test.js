// 微信资料（昵称 / 头像）的测试。
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

// ---------- 自动登录（没有登录页） ----------

test('自动登录：没有 token 时先登录，再发原来的请求', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      options.success({ data: { code: 0, data: { token: 'auto-token', userId: 7 } } })
    } else {
      options.success({ data: { code: 0, data: { ok: true } } })
    }
  })
  const auth = require('../utils/auth.js')
  auth.clear()

  const request = require('../utils/request.js')
  return request.get('/api/v1/me/relations').then(function (data) {
    assertEqual(requests.length, 2)
    assertEqual(requests[0].url.indexOf('/api/v1/auth/login') > 0, true)
    assertEqual(requests[1].url.indexOf('/api/v1/me/relations') > 0, true)
    // 第二次带着刚拿到的令牌
    assertEqual(requests[1].header.Authorization, 'Bearer auto-token')
    assertEqual(auth.get(), 'auto-token')
    assertEqual(data.ok, true)
    // 没有任何跳转 —— 登录页已经删了
    assertEqual(state.switchTabUrl, null)
    assertEqual(state.reLaunchUrl, null)
  })
})

test('自动登录：并发两个请求只登录一次（code 是一次性的）', function () {
  let loginCalls = 0
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      loginCalls += 1
      options.success({ data: { code: 0, data: { token: 'auto-token', userId: 7 } } })
    } else {
      options.success({ data: { code: 0, data: { ok: true } } })
    }
  })
  require('../utils/auth.js').clear()

  const request = require('../utils/request.js')
  return Promise.all([request.get('/a'), request.get('/b'), request.get('/c')]).then(function () {
    assertEqual(loginCalls, 1)
  })
})

test('自动登录：已有 token 就不登录', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { ok: true } } })
  })
  require('../utils/auth.js').save('existing-token')

  const request = require('../utils/request.js')
  return request.get('/api/v1/me/relations').then(function () {
    assertEqual(requests.length, 1)
    assertEqual(requests[0].header.Authorization, 'Bearer existing-token')
  })
})

test('自动登录：令牌失效 → 重登一次并重放原请求，用户无感', function () {
  const calls = []
  helpers.stubWx(function (options) {
    calls.push(options)
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      options.success({ data: { code: 0, data: { token: 'fresh-token', userId: 7 } } })
      return
    }
    // 第一次用旧令牌 → 40101；拿到新令牌后重放 → 成功
    if (options.header.Authorization === 'Bearer expired-token') {
      options.success({ data: { code: 40101, message: '登录状态已失效' } })
    } else {
      options.success({ data: { code: 0, data: { ok: true } } })
    }
  })
  const auth = require('../utils/auth.js')
  auth.save('expired-token')

  const request = require('../utils/request.js')
  return request.get('/api/v1/me/relations').then(function (data) {
    assertEqual(data.ok, true)
    assertEqual(auth.get(), 'fresh-token')
    // 原请求被重放了一次，没有无限循环
    assertEqual(calls.length, 3)
  })
})

test('自动登录：令牌指向的用户不存在（40405）→ 同样重登并重放', function () {
  const calls = []
  helpers.stubWx(function (options) {
    calls.push(options)
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      options.success({ data: { code: 0, data: { token: 'fresh-token', userId: 36 } } })
      return
    }
    // 重置开发库后：令牌签名有效，但 sub=36 的用户已经不在了
    if (options.header.Authorization === 'Bearer ghost-token') {
      options.success({ data: { code: 40405, message: '用户不存在' } })
    } else {
      options.success({ data: { code: 0, data: { ok: true } } })
    }
  })
  const auth = require('../utils/auth.js')
  auth.save('ghost-token')

  const request = require('../utils/request.js')
  return request.get('/api/v1/auth/me').then(function (data) {
    assertEqual(data.ok, true)
    assertEqual(auth.get(), 'fresh-token')
    assertEqual(calls.length, 3)
  })
})

test('自动登录：重登后还是 40101 → 放弃，不无限重试', function () {
  let calls = 0
  helpers.stubWx(function (options) {
    calls += 1
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      options.success({ data: { code: 0, data: { token: 'fresh-token', userId: 7 } } })
      return
    }
    options.success({ data: { code: 40101, message: '登录状态已失效' } })
  })
  require('../utils/auth.js').save('expired-token')

  const request = require('../utils/request.js')
  return request.get('/api/v1/me/relations').then(
    function () {
      throw new Error('应该 reject')
    },
    function (body) {
      assertEqual(body.code, 40101)
      // 登录 1 次 + 原请求 2 次（首次 + 重放一次），到此为止
      assertEqual(calls, 3)
    }
  )
})

test('自动登录：拿不到 code 时请求失败，而不是卡住', function () {
  const state = helpers.stubWx(function () {})
  state.loginResponder = function (options) {
    options.success({ code: '' })
  }
  const auth = require('../utils/auth.js')
  auth.clear()

  const request = require('../utils/request.js')
  return request.get('/api/v1/me/relations').then(
    function () {
      throw new Error('应该 reject')
    },
    function () {
      assertEqual(auth.get(), '')
    }
  )
})

// ---------- 我的页：设置资料 ----------

test('我的页：保存资料带上昵称与头像路径', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { userId: 7, nickname: '小明', avatarUrl: '/uploads/a.png' } } })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))
  page.setData({ draftNickname: '小明', draftAvatarPath: '/uploads/a.png' })
  page.onSave()

  return Promise.resolve().then(function () {
    const save = requests.filter(function (r) {
      return r.url.indexOf('/api/v1/users/profile') > 0
    })[0]
    assertEqual(save !== undefined, true)
    assertEqual(save.data.nickname, '小明')
    assertEqual(save.data.avatarUrl, '/uploads/a.png')
  })
})

test('我的页：选择微信昵称后以 form 提交的值为准（开发者工具不触发 bindinput）', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { userId: 7, nickname: '微信昵称', avatarUrl: '' } } })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))
  // 模拟开发者工具：原生输入框里已经是「微信昵称」，但 data 还停在旧值
  page.setData({ draftNickname: '旧昵称' })
  page.onSave({ detail: { value: { nickname: ' 微信昵称 ' } } })

  assertEqual(page.data.draftNickname, '微信昵称')
  return Promise.resolve().then(function () {
    const save = requests.filter(function (r) {
      return r.url.indexOf('/api/v1/users/profile') > 0
    })[0]
    assertEqual(save !== undefined, true)
    assertEqual(save.data.nickname, '微信昵称')
  })
})

test('我的页：表单提交空昵称时不发保存请求', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))
  page.setData({ draftNickname: '旧昵称' })

  page.onSave({ detail: { value: { nickname: '   ' } } })

  assertEqual(state.requestOptions, null)
  assertEqual(state.toast.title, '先填个昵称')
})

test('我的页：昵称输入框拿到的是微信预填的值', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))

  page.onNicknameInput({ detail: { value: '微信昵称' } })

  assertEqual(page.data.draftNickname, '微信昵称')
})

test('我的页：选完头像就上传，上传成功才更新草稿', function () {
  const state = helpers.stubWx(function () {})
  state.uploadResponder = function (options) {
    options.success({ data: JSON.stringify({ code: 0, data: { url: '/uploads/new.png' } }) })
  }

  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))
  page.onChooseAvatar({ detail: { avatarUrl: 'wxfile://tmp/avatar.png' } })

  return Promise.resolve().then(function () {
    const upload = state.uploadOptions
    assertEqual(upload !== null, true)
    assertEqual(upload.filePath, 'wxfile://tmp/avatar.png')
    assertEqual(page.data.draftAvatarPath, '/uploads/new.png')
    assertEqual(page.data.draftAvatarUrl, require('../config.js').BASE_URL + '/uploads/new.png')
  })
})

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
