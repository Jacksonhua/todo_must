// 首页的纯展示映射。
//
// 页面只负责"取数据 + setData"，把接口字段翻成文案的逻辑放在这里，
// 既让 index.js 保持在 300 行以内，也方便单独测。
const format = require('../../utils/format.js')
const avatar = require('../../utils/avatar.js')
const url = require('../../utils/url.js')

function mapSupervised(item) {
  var face = avatar.avatarOf(item.supervisorNickname, item.supervisorId)
  var goal = item.currentGoal
  return Object.assign({}, item, {
    hasGoal: !!goal,
    dueLabel: format.dueLabel(goal ? goal.dueDate : null),
    // 只有**到期日不晚于今天**的目标才能打卡。
    // 今天打完卡后当前目标就是明天那一条 —— 不拦的话用户能连着打，
    // 把链条一路顶到后天。后端也会拒（42211），这里只是别把按钮亮出来。
    canCheckIn: !!goal && goal.dueDate <= format.todayKey(),
    progressText: progressText(item.itemTotal, item.itemDone),
    // 服务端存的是相对路径（/uploads/xxx.jpg），<image src> 要绝对地址
    supervisorAvatarUrl: url.absolute(item.supervisorAvatarUrl),
    supervisorAvatarInitial: face.initial,
    supervisorAvatarBg: face.background,
    streakText: contractText(item)
  })
}

function mapSupervisor(item) {
  var face = avatar.avatarOf(item.supervisedNickname, item.supervisedId)
  var goal = item.currentGoal
  return Object.assign({}, item, {
    hasGoal: !!goal,
    dueLabel: format.dueLabel(goal ? goal.dueDate : null),
    canCheckIn: false,
    progressText: progressText(item.itemTotal, item.itemDone),
    daysText: format.daysSinceText(item.daysSinceLastCheckin),
    supervisedAvatarUrl: url.absolute(item.supervisedAvatarUrl),
    supervisedAvatarInitial: face.initial,
    supervisedAvatarBg: face.background,
    streakText: contractText(item)
  })
}

/**
 * 契约状态的一行文案：连续几天 + 有没有豁免。
 *
 * <p>豁免用「到期日」而不是「有/无」—— 用户真正要知道的是"我这张到什么时候有效"。
 */
function contractText(item) {
  var streak = item.streakCount || 0
  var text = streak > 0 ? '连续 ' + streak + ' 天' : '还没开始连胜'
  if (item.immunityExpiresAt) {
    text += ' · 豁免到 ' + format.dayLabel(String(item.immunityExpiresAt).slice(0, 10))
  }
  return text
}

// 没有清单就不显示「0/0」—— 那看起来像"你一项都没做"
function progressText(total, done) {
  if (!total) {
    return ''
  }
  return done + '/' + total
}

function greetingOf(hour) {
  if (hour < 6) {
    return '还没睡呀'
  }
  if (hour < 11) {
    return '早上好'
  }
  if (hour < 14) {
    return '中午好'
  }
  if (hour < 18) {
    return '下午好'
  }
  return '晚上好'
}

module.exports = {
  mapSupervised: mapSupervised,
  mapSupervisor: mapSupervisor,
  greetingOf: greetingOf
}
