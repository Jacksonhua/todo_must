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

test('首页：去打卡带上 goalId、标题与到期日', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  page.onCheckIn({
    currentTarget: { dataset: { goalid: '100', title: '背单词', duedate: '2026-11-14' } }
  })

  assertEqual(state.navigateUrl.indexOf('/pages/checkin/checkin?goalId=100') === 0, true)
  assertEqual(state.navigateUrl.indexOf('dueDate=2026-11-14') > 0, true)
})

test('首页：没有 goalId 就不跳', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  page.onCheckIn({ currentTarget: { dataset: {} } })

  assertEqual(state.navigateUrl, null)
})

test('首页：看动态带上有序对', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  page.onOpenRelation({ currentTarget: { dataset: { supervised: '7', supervisor: '9' } } })

  assertEqual(state.navigateUrl, '/pages/relation/relation?supervisedId=7&supervisorId=9')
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

test('首页：我监督的卡片带着 supervisorId —— 否则看动态会拼出 undefined', function () {  const state = helpers.stubWx(function (options) {
    options.success({
      data: {
        code: 0,
        data: {
          asSupervised: [],
          asSupervisor: [{ supervisedId: 7, supervisorId: 9, supervisedNickname: '小红', currentGoal: null }]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  return page.load().then(function () {
    const item = page.data.asSupervisor[0]
    assertEqual(item.supervisorId, 9)
    page.onOpenRelation({
      currentTarget: { dataset: { supervised: String(item.supervisedId), supervisor: String(item.supervisorId) } }
    })
    assertEqual(state.navigateUrl, '/pages/relation/relation?supervisedId=7&supervisorId=9')
  })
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

test('首页：改明天的目标 —— 只提交标题，不动到期日', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: {} } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  page.onEditGoal({ currentTarget: { dataset: { goalid: 100, title: '跑步' } } })
  assertEqual(page.data.editingGoalId, 100)
  assertEqual(page.data.draftTitle, '跑步')

  page.onDraftTitleInput({ detail: { value: '  跑 5 公里  ' } })
  return page.onSaveTitle({ currentTarget: { dataset: { goalid: 100 } } }).then(function () {
    const save = requests.filter(function (r) {
      return r.url.indexOf('/title') > 0
    })[0]
    assertEqual(save !== undefined, true)
    assertEqual(save.url.indexOf('/api/v1/goals/100/title') > 0, true)
    // 去首尾空格，且只有 title 一个字段
    assertEqual(save.data.title, '跑 5 公里')
    assertEqual(Object.keys(save.data).length, 1)
    assertEqual(page.data.editingGoalId, '')
  })
})

test('首页：标题留空就不发请求', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: {} } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/index/index.js'))

  page.onEditGoal({ currentTarget: { dataset: { goalid: 100, title: '跑步' } } })
  page.onDraftTitleInput({ detail: { value: '   ' } })
  page.onSaveTitle({ currentTarget: { dataset: { goalid: 100 } } })

  assertEqual(requests.length, 0)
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

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
