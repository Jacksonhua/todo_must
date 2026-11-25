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

test('首页：我监督的卡片带着 supervisorId —— 否则看动态会拼出 undefined', function () {
  const state = helpers.stubWx(function (options) {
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

test('我的：结束关系要二次确认', function () {
  const state = helpers.stubWx(function (options) {
    options.success({ data: { code: 0, data: null } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))

  page.onDissolve({ currentTarget: { dataset: { supervised: '7', supervisor: '9' } } })

  assertEqual(state.modal !== null, true)
  assertEqual(state.modal.title, '结束这段关系？')
})

test('我的：退出登录清掉 token 并回登录页', function () {
  const auth = require('../utils/auth.js')
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/mine/mine.js'))
  auth.save('token-abc')

  page.onLogout()

  assertEqual(auth.get(), '')
  assertEqual(state.reLaunchUrl, '/pages/login/login')
})

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
