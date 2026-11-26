// 样式回归测试。
//
// 样式没法真渲染，但这些"踩过一次就不要再踩"的写法可以在文本层面守住。
const fs = require('fs')
const path = require('path')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

function read(relative) {
  return fs.readFileSync(path.join(__dirname, '..', relative), 'utf8')
}

// 取出某个选择器的声明块
function block(css, selector) {
  const index = css.indexOf(selector + ' {')
  if (index < 0) {
    return ''
  }
  const end = css.indexOf('}', index)
  return css.slice(index, end)
}

test('样式：.btn 不能写死 height —— 标签换行会溢出压到下面那个按钮', function () {
  const css = read('app.wxss')
  const btn = block(css, '.btn')

  // 只能用 min-height + padding 撑，写死 height 就会在系统字号调大时翻车
  if (/(^|\n)\s*height:\s*\d/.test(btn)) {
    throw new Error('.btn 写死了 height，应改成 min-height')
  }
  if (!/min-height:\s*\d/.test(btn)) {
    throw new Error('.btn 缺少 min-height')
  }
})

test('样式：.btn 不能同时用固定 line-height 居中', function () {
  const css = read('app.wxss')
  const btn = block(css, '.btn')

  // 固定 line-height（比如 88rpx）只适合单行；多行时第二行会跑到盒子外面
  if (/line-height:\s*\d+rpx/.test(btn)) {
    throw new Error('.btn 用了固定 line-height，多行标签会溢出')
  }
})

test('样式：竖排按钮要用 .btn-stack 包，不靠相邻选择器', function () {
  const css = read('app.wxss')
  if (block(css, '.btn-stack') === '') {
    throw new Error('app.wxss 里没有 .btn-stack')
  }

  // 打卡页和改期页都是"主按钮 + 次要按钮"竖排
  ;['pages/checkin/checkin.wxml', 'pages/postpone/postpone.wxml'].forEach(function (file) {
    const wxml = read(file)
    if (wxml.indexOf('btn-stack') < 0) {
      throw new Error(file + ' 的竖排按钮没有用 .btn-stack 包起来')
    }
  })
})

test('WXML：表达式里不能出现 HTML 实体（&lt; / &gt;）', function () {
  // WXML 不按 HTML 解析 `&lt;`，会报 "Bad attr wx:if ... unexpected ;"。
  // 需要在 JS 里算成布尔值再绑（比如 canAddItem）。这是硬编译错误，必须拦住。
  const dir = path.join(__dirname, '..', 'pages')
  const offenders = []

  fs.readdirSync(dir, { withFileTypes: true })
    .filter(function (entry) {
      return entry.isDirectory()
    })
    .forEach(function (entry) {
      const file = path.join(dir, entry.name, entry.name + '.wxml')
      if (!fs.existsSync(file)) {
        return
      }
      const text = fs.readFileSync(file, 'utf8')
      if (/&lt;|&gt;|&amp;/.test(text)) {
        offenders.push('pages/' + entry.name + '/' + entry.name + '.wxml')
      }
    })

  if (offenders.length > 0) {
    throw new Error('这些 WXML 里用了 HTML 实体，编译会直接失败：' + offenders.join(', '))
  }
})

module.exports = cases
