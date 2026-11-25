// 微信资料（昵称 / 头像）的测试。
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

// ---------- 登录页：零输入 ----------

test('登录页：不再要用户填昵称，直接拿 code 换令牌', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { token: 'new-token', userId: 7 } } })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/login/login.js'))
  page.onSubmit()

  return Promise.resolve().then(function () {
    const login = requests.filter(function (r) {
      return r.url.indexOf('/api/v1/auth/login') > 0
    })[0]
    assertEqual(login !== undefined, true)
    // **零输入**：请求体里只有 code，没有 nickname
    assertEqual(Object.keys(login.data).length, 1)
    assertEqual(login.data.nickname, undefined)
  })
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
