// 展示用的格式化。
//
// 全局时区固定 Asia/Shanghai —— 后端给的时间和日期都按它算，
// 前端**不要**用设备本地时区重新解释，否则跨时区会显示成别的日子。

// 把 'YYYY-MM-DD' 渲染成 '今天' / '明天' / '11月20日'
function dueLabel(dueDate) {
  if (!dueDate) {
    return ''
  }
  const today = new Date()
  const todayKey = dateKey(today)
  const tomorrowKey = dateKey(new Date(today.getTime() + 24 * 3600 * 1000))

  if (dueDate === todayKey) {
    return '今天'
  }
  if (dueDate === tomorrowKey) {
    return '明天'
  }
  const parts = dueDate.split('-')
  if (parts.length !== 3) {
    return dueDate
  }
  return parseInt(parts[1], 10) + '月' + parseInt(parts[2], 10) + '日'
}

// '11月14日 周六'
function dateLabel(date) {
  const week = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][date.getDay()]
  return date.getMonth() + 1 + '月' + date.getDate() + '日 ' + week
}

// 'YYYY-MM-DD'
function dateKey(date) {
  const y = date.getFullYear()
  const m = pad(date.getMonth() + 1)
  const d = pad(date.getDate())
  return y + '-' + m + '-' + d
}

// 'YYYY-MM-DD' → '11月15日'
function dayLabel(dateKeyString) {
  const parts = dateKeyString.split('-')
  return Number(parts[1]) + '月' + Number(parts[2]) + '日'
}

// 'YYYY-MM-DD'
function todayKey() {
  return dateKey(new Date())
}

// 'YYYY-MM-DD' —— 给日期选择器用
function plusDays(dateKeyString, days) {
  const parts = dateKeyString.split('-')
  const date = new Date(
    parseInt(parts[0], 10),
    parseInt(parts[1], 10) - 1,
    parseInt(parts[2], 10) + days
  )
  return dateKey(date)
}

// 'YYYY-MM-DDTHH:mm:ss' → 'MM-DD HH:mm'
function timeLabel(value) {
  if (!value) {
    return ''
  }
  const normalized = String(value).replace('T', ' ')
  return normalized.slice(5, 16)
}

// 'YYYY-MM-DDTHH:mm:ss' → 当天 'HH:mm:ss'，跨天 'MM-DD HH:mm:ss'
function noteTimeLabel(value, now) {
  if (!value) {
    return ''
  }
  const normalized = String(value).replace('T', ' ')
  const date = normalized.slice(0, 10)
  const time = normalized.slice(11, 19)
  // 比完整日期而不是 MM-DD：跨年会撞车。纯日期输入时不要留下尾部空格。
  if (time && date === dateKey(now || new Date())) {
    return time
  }
  return time ? date.slice(5) + ' ' + time : date.slice(5)
}

// 事件类型 → 给人看的话
const EVENT_LABELS = {
  COMPLETED: '完成了',
  NOT_COMPLETED: '还没完成',
  POSTPONED: '改期了',
  // 推给被监督者的纯告知：对方答应了
  INVITATION_ACCEPTED: '接受了邀请',
  // 断卡 / 豁免消耗：都是纯告知，不需要动手
  BROKEN: '断卡了',
  IMMUNITY_USED: '用掉一张豁免'
}

/**
 * 事件类型 → 给人看的话。
 *
 * <p>`late=true` 表示完成时刻晚于到期日 21:00 —— 那是补打卡，
 * 和正常完成要能一眼区分开（时间线上会先有一条「未完成」）。
 */
function eventLabel(type, late) {
  if (type === 'COMPLETED' && late) {
    return '补打卡了'
  }
  return EVENT_LABELS[type] || '有新动态'
}

// '距离今天多少天没打卡（null = 从未打卡）'
function daysSinceText(days) {
  if (days === null || days === undefined) {
    return '还没打过卡'
  }
  if (days <= 0) {
    return '今天打过卡'
  }
  return '已经 ' + days + ' 天没打卡'
}

function pad(value) {
  return value < 10 ? '0' + value : '' + value
}

module.exports = {
  dueLabel: dueLabel,
  dateLabel: dateLabel,
  dateKey: dateKey,
  dayLabel: dayLabel,
  todayKey: todayKey,
  plusDays: plusDays,
  timeLabel: timeLabel,
  noteTimeLabel: noteTimeLabel,
  daysSinceText: daysSinceText,
  eventLabel: eventLabel
}
