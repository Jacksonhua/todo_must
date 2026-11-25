// 收件箱 / 事件详情 / 关系动态的测试。
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

// ---------- 收件箱 ----------

test('收件箱：列出事件并映射文案', function () {
  const state = helpers.stubWx(function (options) {
    options.success({
      data: {
        code: 0,
        data: {
          total: 2,
          list: [
            {
              id: 300,
              type: 'COMPLETED',
              goalTitle: '背单词',
              note: '今天背了 20 个',
              createdAt: '2026-11-14T10:03:00',
              readAt: null,
              confirmedAt: null,
              supervisedNickname: '小红'
            },
            {
              id: 301,
              type: 'NOT_COMPLETED',
              goalTitle: '跑步',
              note: '',
              createdAt: '2026-11-14T21:00:00',
              readAt: '2026-11-14T21:05:00',
              confirmedAt: '2026-11-14T21:10:00',
              supervisedNickname: '小红'
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  return page.load().then(function () {
    assertEqual(page.data.list.length, 2)
    assertEqual(page.data.list[0].label, '完成了')
    assertEqual(page.data.list[1].label, '还没完成')
    assertEqual(page.data.list[0].timeText, '11-14 10:03')
    // 有一条未读 -> tabBar 上要有角标
    assertEqual(state.tabBadge.index, 1)
    assertEqual(state.tabBadge.text, '1')
  })
})

test('收件箱：点一条进详情', function () {
  const state = helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  page.onOpen({ currentTarget: { dataset: { id: '300' } } })

  assertEqual(state.navigateUrl, '/pages/event/event?eventId=300')
})

// ---------- 事件详情 ----------

test('事件详情：加载详情并标记已读', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/api/v1/events/300') > 0 && options.method === 'GET') {
      options.success({
        data: {
          code: 0,
          data: {
            id: 300,
            type: 'COMPLETED',
            goalTitle: '背单词',
            note: '今天背了 20 个',
            createdAt: '2026-11-14T10:03:00',
            confirmedAt: null,
            supervisedNickname: '小红',
            comments: [{ id: 900, content: '厉害', createdAt: '2026-11-14T11:00:00' }]
          }
        }
      })
    } else {
      options.success({ data: { code: 0, data: null } })
    }
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))
  page.onLoad({ eventId: '300' })

  return Promise.resolve().then(function () {
    return Promise.resolve()
  }).then(function () {
    assertEqual(page.data.goalTitle, '背单词')
    assertEqual(page.data.label, '完成了')
    assertEqual(page.data.comments.length, 1)
    assertEqual(page.data.comments[0].timeText, '11-14 11:00')
    // 进详情就标记已读
    const read = requests.filter(function (r) {
      return r.url.indexOf('/read') > 0
    })[0]
    assertEqual(read !== undefined, true)
  })
})

test('事件详情：还没确认过 → 弹一次订阅弹窗', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { confirmed: true, remainingCount: 2 } } })
  })
  state.subscribeResponder = function (options) {
    options.complete({ 'tmpl-1': 'accept' })
  }

  const config = require('../config.js')
  const original = config.SUBSCRIBE_TEMPLATE_ID
  config.SUBSCRIBE_TEMPLATE_ID = 'tmpl-1'

  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))
  page.setData({ eventId: '300', content: '厉害', confirmedAt: null })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.subscribeOptions !== null, true)
    const post = requests.filter(function (r) {
      return r.url.indexOf('/interactions') > 0
    })[0]
    assertEqual(post.data.content, '厉害')
    assertEqual(post.data.granted, true)
    config.SUBSCRIBE_TEMPLATE_ID = original
  })
})

test('事件详情：已经确认过了 → 不再弹窗，只评论', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    options.success({ data: { code: 0, data: { confirmed: false, remainingCount: 1 } } })
  })
  state.subscribeResponder = function (options) {
    options.complete({ 'tmpl-1': 'accept' })
  }

  const config = require('../config.js')
  const original = config.SUBSCRIBE_TEMPLATE_ID
  config.SUBSCRIBE_TEMPLATE_ID = 'tmpl-1'

  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))
  page.setData({ eventId: '300', content: '再接再厉', confirmedAt: '2026-11-14T11:00:00' })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.subscribeOptions, null)
    const post = requests.filter(function (r) {
      return r.url.indexOf('/interactions') > 0
    })[0]
    assertEqual(post.data.granted, false)
    assertEqual(post.data.content, '再接再厉')
    config.SUBSCRIBE_TEMPLATE_ID = original
  })
})

// ---------- 关系动态 ----------

test('关系动态：加载这条链的时间线', function () {
  const state = helpers.stubWx(function (options) {
    options.success({
      data: {
        code: 0,
        data: {
          total: 1,
          list: [
            {
              id: 300,
              type: 'COMPLETED',
              goalTitle: '背单词',
              createdAt: '2026-11-14T10:03:00',
              completedAt: '2026-11-14T10:03:00',
              comments: [{ id: 900, content: '厉害', createdAt: '2026-11-14T11:00:00' }]
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/relation/relation.js'))

  page.onLoad({ supervisedId: '7', supervisorId: '9' })

  return Promise.resolve().then(function () {
    assertEqual(state.requestOptions.url.indexOf('/api/v1/relations/7/9/events') > 0, true)
    assertEqual(page.data.list.length, 1)
    assertEqual(page.data.list[0].label, '完成了')
    assertEqual(page.data.list[0].commentList.length, 1)
  })
})

test('关系动态：supervisorId 是 undefined 就不发请求（不弹 40003）', function () {
  const state = helpers.stubWx(function () {})

  const page = helpers.instantiate(helpers.loadPage('../pages/relation/relation.js'))
  page.onLoad({ supervisedId: '7', supervisorId: 'undefined' })

  assertEqual(state.requestOptions, null)
  assertEqual(page.data.loading, false)
})

test('关系动态：缺参数也不发请求', function () {
  const state = helpers.stubWx(function () {})

  const page = helpers.instantiate(helpers.loadPage('../pages/relation/relation.js'))
  page.onLoad({})

  assertEqual(state.requestOptions, null)
  assertEqual(page.data.loading, false)
})

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
