// 收件箱 / 事件详情的测试。
const helpers = require('./helpers.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

// ---------- 收件箱 ----------

test('收件箱：列出事件并映射文案', function () {
  const state = helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/feedback') > 0) {
      options.success({ data: { code: 0, data: [] } })
      return
    }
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
              counterpartNickname: '小红'
            },
            {
              id: 301,
              type: 'NOT_COMPLETED',
              goalTitle: '跑步',
              note: '',
              createdAt: '2026-11-14T21:00:00',
              readAt: '2026-11-14T21:05:00',
              confirmedAt: '2026-11-14T21:10:00',
              counterpartNickname: '小红'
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

test('收件箱：监督者的回应出现在「对方回应」里，并计入角标', function () {
  const state = helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/feedback') > 0) {
      options.success({
        data: {
          code: 0,
          data: [
            {
              id: 300,
              type: 'COMPLETED',
              goalTitle: '背单词',
              createdAt: '2026-11-14T10:03:00',
              confirmedAt: '2026-11-14T11:00:00',
              supervisedReadAt: null,
              supervisorNickname: '小明',
              comments: [
                { id: 901, content: '上一条', createdAt: '2026-11-14T10:30:00' },
                { id: 900, content: '厉害', createdAt: '2026-11-14T11:00:00' }
              ]
            }
          ]
        }
      })
      return
    }
    // 待办那条已经确认过了，角标不该算它
    options.success({
      data: {
        code: 0,
        data: {
          total: 1,
          list: [
            {
              id: 400,
              type: 'COMPLETED',
              goalTitle: '跑步',
              note: '',
              createdAt: '2026-11-14T09:00:00',
              readAt: '2026-11-14T09:05:00',
              confirmedAt: '2026-11-14T09:06:00',
              counterpartNickname: '小红'
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  return page.load().then(function () {
    assertEqual(page.data.feedback.length, 1)
    const item = page.data.feedback[0]
    assertEqual(item.supervisorNickname, '小明')
    // 列表上放**最近一条**评论，不是最早那条
    assertEqual(item.commentText, '厉害')
    assertEqual(item.responseText, '确认了 · 评论了')
    assertEqual(item.unread, true)
    // 待处理已读 + 回应未读 → 角标 1
    assertEqual(state.tabBadge.text, '1')
  })
})

test('对方回应：只确认、只评论都能区分', function () {
  const state = helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/feedback') > 0) {
      options.success({
        data: {
          code: 0,
          data: [
            {
              id: 1,
              type: 'COMPLETED',
              goalTitle: '背单词',
              createdAt: '2026-11-14T10:00:00',
              confirmedAt: '2026-11-14T10:10:00',
              supervisedReadAt: '2026-11-14T10:20:00',
              supervisorNickname: '小明',
              comments: []
            },
            {
              id: 2,
              type: 'NOT_COMPLETED',
              goalTitle: '跑步',
              createdAt: '2026-11-14T21:00:00',
              confirmedAt: null,
              supervisedReadAt: null,
              supervisorNickname: '小明',
              comments: [{ id: 9, content: '加油', createdAt: '2026-11-14T21:10:00' }]
            }
          ]
        }
      })
      return
    }
    options.success({ data: { code: 0, data: { total: 0, list: [] } } })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  return page.load().then(function () {
    assertEqual(page.data.feedback[0].responseText, '确认了')
    assertEqual(page.data.feedback[0].commentText, '')
    assertEqual(page.data.feedback[0].unread, false)
    assertEqual(page.data.feedback[1].responseText, '评论了')
    assertEqual(page.data.feedback[1].commentText, '加油')
    assertEqual(page.data.feedback[1].unread, true)
    // 只有一条未读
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
            counterpartNickname: '小红',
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
  const original = config.SUBSCRIBE_TEMPLATE_DAILY_ID
  config.SUBSCRIBE_TEMPLATE_DAILY_ID = 'tmpl-1'

  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))
  page.setData({ eventId: '300', content: '厉害', confirmedAt: null })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.subscribeOptions !== null, true)
    const post = requests.filter(function (r) {
      return r.url.indexOf('/interactions') > 0
    })[0]
    assertEqual(post.data.content, '厉害')
    assertEqual(post.data.grantedDaily, true)
    config.SUBSCRIBE_TEMPLATE_DAILY_ID = original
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
  const original = config.SUBSCRIBE_TEMPLATE_DAILY_ID
  config.SUBSCRIBE_TEMPLATE_DAILY_ID = 'tmpl-1'

  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))
  page.setData({ eventId: '300', content: '再接再厉', confirmedAt: '2026-11-14T11:00:00' })
  page.onSubmit()

  return Promise.resolve().then(function () {
    assertEqual(state.subscribeOptions, null)
    const post = requests.filter(function (r) {
      return r.url.indexOf('/interactions') > 0
    })[0]
    assertEqual(post.data.grantedDaily, false)
    assertEqual(post.data.content, '再接再厉')
    config.SUBSCRIBE_TEMPLATE_DAILY_ID = original
  })
})

test('事件详情：被监督者只读 —— 没有输入框，提交也不发请求', function () {
  const requests = []
  helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/api/v1/events/300') > 0 && options.method === 'GET') {
      options.success({
        data: {
          code: 0,
          data: {
            id: 300,
            type: 'COMPLETED',
            goalTitle: '背单词',
            note: '',
            createdAt: '2026-11-14T10:03:00',
            confirmedAt: '2026-11-14T11:00:00',
            canInteract: false,
            counterpartNickname: '小红',
            comments: [{ id: 900, content: '厉害', createdAt: '2026-11-14T11:00:00' }]
          }
        }
      })
      return
    }
    options.success({ data: { code: 0, data: null } })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))
  page.onLoad({ eventId: '300' })

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      assertEqual(page.data.canInteract, false)
      assertEqual(page.data.confirmedText, '11-14 11:00')

      // 被监督者不能评论/确认：连请求都不该发
      page.onSubmit()
      const post = requests.filter(function (r) {
        return r.url.indexOf('/interactions') > 0
      })[0]
      assertEqual(post, undefined)
    })
})

test('事件详情：未完成事件的按钮是「评论，并继续接收提醒」', function () {
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/300') > 0 && options.method === 'GET') {
      options.success({
        data: {
          code: 0,
          data: {
            id: 300,
            type: 'NOT_COMPLETED',
            goalTitle: '背单词',
            note: '',
            createdAt: '2026-11-14T21:00:00',
            confirmedAt: null,
            canInteract: true,
            goalCompletedAt: null,
            lateCompletion: false,
            counterpartNickname: '小红',
            comments: []
          }
        }
      })
      return
    }
    options.success({ data: { code: 0, data: null } })
  })

  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))
  page.onLoad({ eventId: '300' })

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      // 以前判断的是 'MISSED'，导致这里永远显示「评论并确认」
      assertEqual(page.data.confirmLabel, '评论，并继续接收提醒')
      assertEqual(page.data.isMissed, true)
      assertEqual(page.data.superseded, false)
    })
})

test('收件箱：21 点后补打卡 —— 完成标「补打卡了」，未完成带「后来补上了」', function () {
  const state = helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/feedback') > 0) {
      options.success({ data: { code: 0, data: [] } })
      return
    }
    options.success({
      data: {
        code: 0,
        data: {
          total: 2,
          list: [
            {
              id: 300,
              type: 'NOT_COMPLETED',
              goalTitle: '背单词',
              note: '',
              createdAt: '2026-11-14T21:00:00',
              readAt: null,
              confirmedAt: null,
              goalCompletedAt: '2026-11-14T22:10:00',
              lateCompletion: false,
              counterpartNickname: '小红'
            },
            {
              id: 301,
              type: 'COMPLETED',
              goalTitle: '背单词',
              note: '补上了',
              createdAt: '2026-11-14T22:10:00',
              readAt: null,
              confirmedAt: null,
              goalCompletedAt: '2026-11-14T22:10:00',
              lateCompletion: true,
              counterpartNickname: '小红'
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  return page.load().then(function () {
    assertEqual(page.data.list[0].label, '还没完成')
    assertEqual(page.data.list[0].lateText, '11-14 22:10')
    assertEqual(page.data.list[1].label, '补打卡了')
    // 补上的那条不用处理；完成那条才是待办
    assertEqual(page.data.list[0].superseded, true)
    assertEqual(page.data.list[0].pending, false)
    assertEqual(page.data.list[1].superseded, false)
    assertEqual(page.data.list[1].pending, true)
    // 角标按「待处理」算，不是按未读：结案那条不占角标
    assertEqual(state.tabBadge.text, '1')
  })
})

test('事件详情：补上后的未完成事件只评论 —— 不弹订阅、不确认', function () {
  const requests = []
  const state = helpers.stubWx(function (options) {
    requests.push(options)
    if (options.url.indexOf('/api/v1/events/300') > 0 && options.method === 'GET') {
      options.success({
        data: {
          code: 0,
          data: {
            id: 300,
            type: 'NOT_COMPLETED',
            goalTitle: '背单词',
            note: '',
            createdAt: '2026-11-14T21:00:00',
            confirmedAt: null,
            canInteract: true,
            goalCompletedAt: '2026-11-14T22:10:00',
            lateCompletion: false,
            counterpartNickname: '小红',
            comments: []
          }
        }
      })
      return
    }
    options.success({ data: { code: 0, data: { confirmed: false, remainingCount: 1 } } })
  })

  const config = require('../config.js')
  const original = config.SUBSCRIBE_TEMPLATE_DAILY_ID
  config.SUBSCRIBE_TEMPLATE_DAILY_ID = 'tmpl-1'

  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))
  page.onLoad({ eventId: '300' })

  return Promise.resolve()
    .then(function () {
      return Promise.resolve()
    })
    .then(function () {
      assertEqual(page.data.superseded, true)
      assertEqual(page.data.confirmLabel, '评论')
      assertEqual(page.data.lateText, '11-14 22:10')

      page.setData({ content: '下次早点' })
      page.onSubmit()

      // 已经补上了：不拉起订阅授权，也不确认
      assertEqual(state.subscribeOptions, null)
      const post = requests.filter(function (r) {
        return r.url.indexOf('/interactions') > 0
      })[0]
      assertEqual(post.data.grantedDaily, false)
      assertEqual(post.data.content, '下次早点')
      config.SUBSCRIBE_TEMPLATE_DAILY_ID = original
    })
})

test('收件箱：看过了但没确认，仍然算待处理、仍然进角标', function () {
  const state = helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/feedback') > 0) {
      options.success({ data: { code: 0, data: [] } })
      return
    }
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
              note: '',
              createdAt: '2026-11-14T10:00:00',
              readAt: '2026-11-14T10:05:00',
              confirmedAt: null,
              goalCompletedAt: '2026-11-14T10:00:00',
              lateCompletion: false,
              counterpartNickname: '小红'
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  return page.load().then(function () {
    assertEqual(page.data.list[0].pending, true)
    // 已读 ≠ 处理完：没确认就还得进角标
    assertEqual(state.tabBadge.text, '1')
  })
})

test('收件箱：待办和消息分成两组', function () {
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/feedback') > 0) {
      options.success({ data: { code: 0, data: [] } })
      return
    }
    options.success({
      data: {
        code: 0,
        data: {
          total: 2,
          list: [
            {
              id: 501, type: 'COMPLETED', goalTitle: '背单词', note: '',
              createdAt: '2026-11-14T10:00:00', readAt: null, confirmedAt: null,
              goalCompletedAt: '2026-11-14T10:00:00', lateCompletion: false,
              counterpartNickname: '小红', receiverId: 9, actionable: true, reason: null
            },
            {
              id: 502, type: 'INVITATION_ACCEPTED', goalTitle: '背单词', note: '',
              createdAt: '2026-11-14T09:00:00', readAt: null, confirmedAt: null,
              goalCompletedAt: '2026-11-14T09:00:00', lateCompletion: false,
              counterpartNickname: '小明', receiverId: 7, actionable: false, reason: null
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  return page.load().then(function () {
    assertEqual(page.data.todoList.length, 1)
    assertEqual(page.data.todoList[0].id, 501)
    assertEqual(page.data.messageList.length, 1)
    assertEqual(page.data.messageList[0].id, 502)
    // 全量列表还在，角标仍按它算
    assertEqual(page.data.list.length, 2)
  })
})

test('收件箱：改期要监督者确认，算待办', function () {
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/feedback') > 0) {
      options.success({ data: { code: 0, data: [] } })
      return
    }
    options.success({
      data: {
        code: 0,
        data: {
          total: 1,
          list: [
            {
              id: 401,
              type: 'POSTPONED',
              goalTitle: '背单词',
              note: '',
              createdAt: '2026-11-14T12:00:00',
              readAt: null,
              confirmedAt: null,
              goalCompletedAt: null,
              lateCompletion: false,
              counterpartNickname: '小红',
              receiverId: 9,
              actionable: true
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  return page.load().then(function () {
    assertEqual(page.data.list[0].label, '改期了')
    assertEqual(page.data.list[0].pending, true)
  })
})

test('收件箱：发给被监督者的提醒是消息，不是待办', function () {
  helpers.stubWx(function (options) {
    if (options.url.indexOf('/api/v1/events/feedback') > 0) {
      options.success({ data: { code: 0, data: [] } })
      return
    }
    options.success({
      data: {
        code: 0,
        data: {
          total: 1,
          list: [
            {
              id: 400,
              type: 'INVITATION_ACCEPTED',
              goalTitle: '背单词',
              note: '',
              createdAt: '2026-11-14T10:00:00',
              readAt: null,
              confirmedAt: null,
              goalCompletedAt: '2026-11-14T10:00:00',
              lateCompletion: false,
              counterpartNickname: '小明',
              receiverId: 7,
              // 收件人不是我（监督者）→ 这条不需要我处理
              actionable: false
            }
          ]
        }
      }
    })
  })
  const page = helpers.instantiate(helpers.loadPage('../pages/inbox/inbox.js'))

  return page.load().then(function () {
    assertEqual(page.data.list[0].label, '接受了邀请')
    assertEqual(page.data.list[0].pending, false)
    assertEqual(page.data.list[0].counterpartNickname, '小明')
  })
})

test('事件详情：键盘弹起时评论栏抬高，失焦落回', function () {
  helpers.stubWx(function () {})
  const page = helpers.instantiate(helpers.loadPage('../pages/event/event.js'))

  page.onKeyboardHeight({ detail: { height: 300 } })
  assertEqual(page.data.keyboardHeight, 300)

  page.onCommentBlur()
  assertEqual(page.data.keyboardHeight, 0)
})

// ---------- 工具 ----------

function assertEqual(actual, expected) {
  if (actual !== expected) {
    throw new Error('期望 ' + JSON.stringify(expected) + '，实际 ' + JSON.stringify(actual))
  }
}

module.exports = cases
