// 头像兜底。
//
// 大多数人不会设置微信头像 —— 那就显示昵称的第一个字，配一个**稳定的**颜色
// （同一个人每次进来颜色一样，不会闪）。
const PALETTE = [
  'linear-gradient(135deg, #5B6CFF, #8A5BFF)',
  'linear-gradient(135deg, #FF7A59, #FFB25B)',
  'linear-gradient(135deg, #22C07D, #4CD7A4)',
  'linear-gradient(135deg, #5EC8F5, #5B6CFF)',
  'linear-gradient(135deg, #F5A524, #FFD166)'
]

/**
 * 昵称的第一个字符。
 *
 * <p>按**码点**取 —— 直接用 charAt 会把 emoji 劈成半个。
 */
function initial(nickname) {
  if (!nickname) {
    return '·'
  }
  const chars = Array.from(String(nickname))
  return chars.length ? chars[0] : '·'
}

/**
 * 根据 id 选一个稳定的颜色。
 */
function colorOf(seed) {
  const n = Math.abs(Number(seed) || 0)
  return PALETTE[n % PALETTE.length]
}

/**
 * 头像要展示的东西：有图用图，没图用首字 + 颜色。
 */
function avatarOf(nickname, id) {
  return {
    initial: initial(nickname),
    background: colorOf(id)
  }
}

module.exports = {
  initial: initial,
  colorOf: colorOf,
  avatarOf: avatarOf
}
