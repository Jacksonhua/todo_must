// URL 拼装。
const config = require('../config.js')

/**
 * 把服务端的**相对路径**变成可直接访问的绝对地址。
 *
 * <p>头像存的是 `/uploads/xxx.png`，小程序要的是能直接塞进 <image src> 的地址 ✓
 */
function absolute(path) {
  if (!path) {
    return ''
  }
  if (/^https?:\/\//i.test(path)) {
    return path
  }
  return config.BASE_URL + (path.charAt(0) === '/' ? path : '/' + path)
}

module.exports = {
  absolute: absolute
}
