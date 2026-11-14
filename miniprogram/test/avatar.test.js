// 头像兜底的测试。
const assert = require('node:assert/strict')

const avatar = require('../utils/avatar.js')

const cases = []

function test(name, fn) {
  cases.push({ name: name, fn: fn })
}

test('没有昵称时用中点兜底', function () {
  assert.equal(avatar.initial(''), '·')
  assert.equal(avatar.initial(null), '·')
})

test('取昵称的第一个字', function () {
  assert.equal(avatar.initial('小明'), '小')
})

test('emoji 按码点取，不劈成半个', function () {
  assert.equal(avatar.initial('😀小明'), '😀')
})

test('同一个 id 每次拿到同一个颜色', function () {
  assert.equal(avatar.colorOf(7), avatar.colorOf(7))
})

test('不同 id 拿到不同颜色', function () {
  assert.notEqual(avatar.colorOf(7), avatar.colorOf(8))
})

test('avatarOf 一次给全', function () {
  const face = avatar.avatarOf('小明', 7)

  assert.equal(face.initial, '小')
  assert.ok(face.background.indexOf('gradient') > 0)
})

module.exports = cases
