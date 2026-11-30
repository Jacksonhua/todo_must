// 页面逻辑的测试。
//
// 页面模块在 require 时会调用全局的 Page()，所以先装好 wx / Page 桩再 require。
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

// ---------- 首页 ----------

test('首页：把关系数据映射成展示用的文案', function () {
  const format = require('../utils/format.js')
  const today = format.todayKey()
  const state = helpers.stubWx(function (options) {
    options.success({
      data: {
        code: 0,
        data: {
          asSupervised: [
            { supervisorId: 9, supervisorNickname: '小明', currentGoal: { id: 100, dueDate: today } }
          ],
          asSupervisor: [
            {
              supervisedId: 7,
              supervisedNickname: '小红',
              currentGoal: null,
              remainingCount: 2,
              unreadCount: 1,
              daysSinceLastCheckin: 3
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  return page.load().then(function () {
    assertEqual(page.data.loading, false)
    assertEqual(page.data.asSupervised[0].hasGoal, true)
    assertEqual(page.data.asSupervised[0].dueLabel, '今天')
    assertEqual(page.data.asSupervisor[0].hasGoal, false)
    assertEqual(page.data.asSupervisor[0].daysText, '已经 3 天没打卡')
    assertEqual(state.requestOptions.url.indexOf('/api/v1/me/relations') > 0, true)
  })
})

test('首页：断卡的关系显示成「关系已断」，能重新邀请', function () {
  const state = helpers.stubWx(function (options) {
    options.success({
      data: {
        code: 0,
        data: {
          asSupervised: [],
          asSupervisor: [],
          broken: [
            {
              supervisedId: 7,
              supervisorId: 9,
              counterpartNickname: '小明',
              counterpartAvatarUrl: '',
              iAmSupervised: true,
              generation: 2,
              streakCount: 6
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  return page.load().then(function () {
    assertEqual(page.data.broken.length, 1)
    assertEqual(page.data.broken[0].brokenText, '你的契约断了，第 2 代')
    assertEqual(page.data.broken[0].streakText, '断之前连续 6 天')
    // 全是断卡关系时不算「空」—— 空状态卡片不该盖住它
    assertEqual(page.data.isEmpty, false)

    page.onInvite()
    assertEqual(state.navigateUrl, '/pages/invite/invite')
  })
})

test('首页：点卡片进目标详情（打卡按钮已经收进详情页）', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  page.onOpenGoal({ currentTarget: { dataset: { goalid: '100' } } })

  assertEqual(state.navigateUrl, '/pages/goal/goal?goalId=100')
})

test('首页：没有 goalId（链断了）点卡片不跳', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  page.onOpenGoal({ currentTarget: { dataset: {} } })

  assertEqual(state.navigateUrl, null)
})

test('首页：卡片上没有「去打卡」「看动态」按钮 —— 整卡点进详情', function () {
  const fs = require('fs')
  const path = require('path')
  const wxml = fs.readFileSync(path.join(__dirname, '..', 'pages/index/index.wxml'), 'utf8')

  // 用户的要求：首页只有卡片，一个按钮都不要。
  // 打卡在目标详情页里；关系动态页已经删掉（并入日历的当日详情）。
  assertEqual(wxml.indexOf('去打卡') < 0, true)
  assertEqual(wxml.indexOf('看动态') < 0, true)
  assertEqual(wxml.indexOf('onOpenRelation') < 0, true)
})

test('首页：头像相对路径转成绝对地址', function () {
  const config = require('../config.js')
  helpers.stubWx(function (options) {
    options.success({
      data: {
        code: 0,
        data: {
          asSupervised: [
            { supervisorId: 9, supervisorNickname: '小明', supervisorAvatarUrl: '/uploads/a.png', currentGoal: null }
          ],
          asSupervisor: [
            {
              supervisedId: 7,
              supervisorId: 9,
              supervisedNickname: '小红',
              supervisedAvatarUrl: '/uploads/b.png',
              currentGoal: null
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  return page.load().then(function () {
    // 服务端存的是 /uploads/xxx，<image src> 必须是绝对地址，否则图不出来
    assertEqual(page.data.asSupervised[0].supervisorAvatarUrl, config.BASE_URL + '/uploads/a.png')
    assertEqual(page.data.asSupervisor[0].supervisedAvatarUrl, config.BASE_URL + '/uploads/b.png')
  })
})

test('URL 工具：BASE_URL 是 https 时，把后端拼出的 http 地址升级成 https', function () {
  const url = require('../utils/url.js')
  const config = require('../config.js')
  const original = config.BASE_URL

  try {
    config.BASE_URL = 'https://wx.whhlovexmy.cn'
    assertEqual(
      url.absolute('http://wx.whhlovexmy.cn/uploads/a.png'),
      'https://wx.whhlovexmy.cn/uploads/a.png'
    )
    // 本地联调 BASE_URL 是 http 时，不要强行升级
    config.BASE_URL = 'http://192.168.1.4:8080'
    assertEqual(url.absolute('http://192.168.1.4:8080/uploads/a.png'),
      'http://192.168.1.4:8080/uploads/a.png')
  } finally {
    config.BASE_URL = original
  }
})

test('首页：头像加载失败 → 退回首字母，不留一个空白圆', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'), {
    asSupervisor: [
      {
        supervisedId: 7,
        supervisedAvatarUrl: 'http://x/uploads/a.png',
        supervisedAvatarInitial: '红'
      }
    ],
    asSupervised: []
  })

  page.onAvatarError({
    currentTarget: { dataset: { index: 0, side: 'supervisor' } },
    detail: { errMsg: 'GET http://x/uploads/a.png 403' }
  })

  assertEqual(page.data.asSupervisor[0].supervisedAvatarUrl, '')
  // 首字母兜底必须还在，否则退化成空白
  assertEqual(page.data.asSupervisor[0].supervisedAvatarInitial, '红')
})

test('首页：头像加载失败时不动别的卡片', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'), {
    asSupervised: [
      { supervisorId: 9, supervisorAvatarUrl: 'http://x/uploads/ok.png' },
      { supervisorId: 10, supervisorAvatarUrl: 'http://x/uploads/bad.png' }
    ],
    asSupervisor: []
  })

  page.onAvatarError({ currentTarget: { dataset: { index: 1, side: 'supervised' } }, detail: {} })

  assertEqual(page.data.asSupervised[0].supervisorAvatarUrl, 'http://x/uploads/ok.png')
  assertEqual(page.data.asSupervised[1].supervisorAvatarUrl, '')
})

test('首页：还没到期的目标不给打卡按钮 —— 今天打完卡后当前目标是明天那条', function () {
  const format = require('../utils/format.js')
  const today = format.todayKey()
  const tomorrow = format.plusDays(today, 1)

  helpers.stubWx(function (options) {
    options.success({
      data: {
        code: 0,
        data: {
          asSupervised: [
            { supervisorId: 9, supervisorNickname: '小明', currentGoal: { id: 100, dueDate: today, title: '背单词' } },
            { supervisorId: 10, supervisorNickname: '小红', currentGoal: { id: 200, dueDate: tomorrow, title: '跑步' } }
          ],
          asSupervisor: []
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  return page.load().then(function () {
    // 今天到期 → 可以打
    assertEqual(page.data.asSupervised[0].canCheckIn, true)
    // 明天到期 → 不能提前打，否则能在同一天里把链条一路顶到后天
    assertEqual(page.data.asSupervised[1].canCheckIn, false)
  })
})

test('首页：过期没打的目标仍然可以补打', function () {
  const format = require('../utils/format.js')
  const yesterday = format.plusDays(format.todayKey(), -1)

  helpers.stubWx(function (options) {
    options.success({
      data: {
        code: 0,
        data: {
          asSupervised: [
            { supervisorId: 9, supervisorNickname: '小明', currentGoal: { id: 100, dueDate: yesterday, title: '背单词' } }
          ],
          asSupervisor: []
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  return page.load().then(function () {
    assertEqual(page.data.asSupervised[0].canCheckIn, true)
  })
})

// ---------- 我的 ----------

test('我的：加载当前用户与关系', function () {
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/auth/me') > 0) {
      options.success({ data: { code: 0, data: { userId: 7, nickname: '小明', avatarUrl: '' } } })
    } else {
      options.success({
        data: { code: 0, data: { asSupervised: [], asSupervisor: [{ supervisedId: 8, supervisedNickname: '小红' }] } }
      })
    }
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))

  return page.load().then(function () {
    assertEqual(page.data.nickname, '小明')
    assertEqual(page.data.asSupervisor.length, 1)
  })
})

test('我的：头像相对路径转成绝对地址，保存时提交相对路径', function () {
  const config = require('../config.js')
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/auth/me') > 0) {
      options.success({ data: { code: 0, data: { userId: 7, nickname: '小明', avatarUrl: '/uploads/a.png' } } })
    } else {
      options.success({ data: { code: 0, data: { asSupervised: [], asSupervisor: [] } } })
    }
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))

  return page.load().then(function () {
    assertEqual(page.data.avatarUrl, config.BASE_URL + '/uploads/a.png')
    assertEqual(page.data.avatarPath, '/uploads/a.png')
  })
})

test('我的：头像加载失败 → 退回首字母，不留一个空白圆', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'), {
    avatarUrl: 'http://x/uploads/a.png',
    draftAvatarUrl: 'http://x/uploads/b.png'
  })

  page.onAvatarError({ detail: { errMsg: 'fail' } })
  page.onDraftAvatarError({ detail: { errMsg: 'fail' } })

  assertEqual(page.data.avatarUrl, '')
  assertEqual(page.data.draftAvatarUrl, '')
})

test('我的：底部显示版本戳 —— 用来确认手机上跑的是不是新包', function () {
  const config = require('../config.js')
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))

  assertEqual(page.data.appVersion, config.APP_VERSION)
  assertEqual(page.data.buildTime, config.BUILD_TIME)
  // 版本号不能是空串，否则这个诊断手段就失效了
  assertEqual(config.APP_VERSION.length > 0, true)
})

test('配置：只有一个订阅模板 id', function () {
  const config = require('../config.js')

  // 一次性订阅是「用户 + 模板」维度：一个模板就是一份授权，拆两个池会多记额度
  assertEqual(typeof config.SUBSCRIBE_TEMPLATE_ID, 'string')
  // 旧的两个模板常量必须彻底删掉，留着就会有人继续用错
  assertEqual(typeof config.SUBSCRIBE_TEMPLATE_DAILY_ID, 'undefined')
  assertEqual(typeof config.SUBSCRIBE_TEMPLATE_BREAK_ID, 'undefined')
})

test('我的：结束关系要二次确认', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: null } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))

  page.onDissolve({ currentTarget: { dataset: { supervised: '7', supervisor: '9' } } })

  assertEqual(state.modal !== null, true)
  assertEqual(state.modal.title, '结束这段关系？')
})

test('我的：页脚只有邀请入口和版本戳（没有退出登录）', function () {
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/auth/me') > 0) {
      options.success({ data: { code: 0, data: { userId: 7, nickname: '小明', avatarUrl: '' } } })
    } else {
      options.success({ data: { code: 0, data: { asSupervised: [], asSupervisor: [] } } })
    }
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))

  // 微信小程序的身份就是 openid，退出之后 wx.login 还是同一个人 ——
  // 有登录页时还能靠"手动进入"假装退出，现在没有登录页，那个按钮只会骗人
  assertEqual(typeof page.onLogout, 'undefined')
})

// ---------- 首页：登录入口与资料面板 ----------

test('首页：没有 token 时显示登录按钮，不发任何请求', function () {
  const state = helpers.stubWx(function (options) {
    throw new Error('未登录时不应该发请求：' + options.url)
  })
  const auth = require('../utils/auth.js')
  auth.clear()
  require('../utils/session.js').reset()

  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))
  page.onShow()

  assertEqual(page.data.needLogin, true)
  assertEqual(page.data.loading, false)
  assertEqual(state.requestOptions, null)
})

test('首页：点登录成功后加载数据，并自动弹出资料面板', function () {
  const calls = []
  helpers.stubWx(function (options) {
    calls.push(options.url)
    if (options.url.indexOf('/api/v1/auth/login') > 0) {
      options.success({
        data: { code: 0, data: { token: 'fresh-token', userId: 7, nickname: '微信用户', avatarUrl: '' } }
      })
      return
    }
    if (options.url.indexOf('/api/v1/auth/me') > 0) {
      options.success({ data: { code: 0, data: { userId: 7, nickname: '微信用户', avatarUrl: '' } } })
      return
    }
    options.success({ data: { code: 0, data: { asSupervised: [], asSupervisor: [] } } })
  })
  const auth = require('../utils/auth.js')
  auth.clear()
  require('../utils/session.js').reset()

  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))
  page.onShow()

  return page.onLogin().then(function () {
    assertEqual(auth.get(), 'fresh-token')
    assertEqual(page.data.needLogin, false)
    assertEqual(page.data.isEmpty, true)
    // 昵称还是「微信用户」且没有头像 → 自动弹资料面板
    assertEqual(page.data.profileSetup, true)
    assertEqual(calls[0].indexOf('/api/v1/auth/login') > 0, true)
  })
})

test('首页：资料面板保存后提交昵称与头像，并关闭面板', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/api/v1/auth/me') > 0) {
      options.success({ data: { code: 0, data: { userId: 7, nickname: '微信用户', avatarUrl: '' } } })
      return
    }
    if (options.url.indexOf('/api/v1/users/profile') > 0) {
      options.success({ data: { code: 0, data: { userId: 7, nickname: '小明', avatarUrl: '/uploads/a.png' } } })
      return
    }
    options.success({ data: { code: 0, data: { asSupervised: [], asSupervisor: [] } } })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'), {
    draftNickname: '小明',
    draftAvatarPath: '/uploads/a.png'
  })

  return page.onSaveProfile().then(function () {
    const save = requests.filter(function (r) {
      return r.url.indexOf('/api/v1/users/profile') > 0
    })[0]
    assertEqual(save !== undefined, true)
    assertEqual(save.data.nickname, '小明')
    assertEqual(save.data.avatarUrl, '/uploads/a.png')
    assertEqual(page.data.profileSetup, false)
  })
})

test('首页：资料面板以 form 提交的昵称为准（开发者工具不触发 bindinput）', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/api/v1/users/profile') > 0) {
      options.success({ data: { code: 0, data: { userId: 7, nickname: '微信昵称', avatarUrl: '' } } })
      return
    }
    options.success({ data: { code: 0, data: { asSupervised: [], asSupervisor: [] } } })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'), {
    draftNickname: '旧昵称'
  })

  return page.onSaveProfile({ detail: { value: { nickname: '微信昵称' } } }).then(function () {
    const save = requests.filter(function (r) {
      return r.url.indexOf('/api/v1/users/profile') > 0
    })[0]
    assertEqual(save !== undefined, true)
    assertEqual(save.data.nickname, '微信昵称')
  })
})

test('首页：点「以后再说」后不再自动弹资料面板', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'), { currentUserId: 7 })

  page.onSkipProfile()
  assertEqual(state.storage.profile_skipped_7, true)

  page.maybePromptProfile({ userId: 7, nickname: '微信用户', avatarUrl: '' })
  assertEqual(page.data.profileSetup, false)
})

test('我的：加载失败显示重试入口，而不是把昵称留成空白', function () {
  helpers.stubWx(function (options) {
    options.success({ data: { code: 50000, message: '服务器内部错误' } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))

  return page.load().then(function () {
    assertEqual(page.data.loading, false)
    assertEqual(page.data.failed, true)
  })
})

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
