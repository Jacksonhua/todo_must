// 文件上传。
const config = require('../config.js')

/**
 * 上传一个本地文件（chooseAvatar 给的是手机本地临时路径）。
 *
 * @param {string} filePath 本地文件路径
 * @param {string} name     服务端接收的表单字段名
 * @returns {Promise<string>} 服务端返回的路径（相对路径）
 */
function upload(filePath, name) {
  return new Promise(function (resolve, reject) {
    wx.uploadFile({
      url: config.BASE_URL + '/api/v1/users/avatar',
      filePath: filePath,
      name: name || 'file',
      header: { Authorization: 'Bearer ' + require('./auth.js').get() },
      success: function (res) {
        var body
        try {
          body = JSON.parse(res.data)
        } catch (e) {
          body = { code: -1, message: '上传响应解析失败' }
        }
        if (body.code === 0) {
          resolve(body.data.url)
          return
        }
        var errors = require('./errors.js')
        wx.showToast({ title: errors.messageOf(body.code), icon: 'none' })
        reject(body)
      },
      fail: function (err) {
        wx.showToast({ title: '上传失败', icon: 'none' })
        reject(err)
      }
    })
  })
}

module.exports = {
  upload: upload
}
