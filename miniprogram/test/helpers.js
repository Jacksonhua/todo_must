// 测试用的桩：装一个假的 wx 和 Page，让页面模块能在 Node 里跑起来。

/**
 * 装一个 wx 桩。
 *
 * @param {Function} [responder] 收到 request options 时的回调（自己决定怎么响应）
 */
function stubWx(responder) {
  const state = {
    requestOptions: null,
    uploadOptions: null,
    uploadResponder: null,
    toast: null,
    modal: null,
    navigateUrl: null,
    redirectUrl: null,
    switchTabUrl: null,
    reLaunchUrl: null,
    subscribeOptions: null,
    subscribeResponder: null,
    tabBadge: null,
    tabBadgeRemoved: null,
    loginOptions: null,
    loginResponder: null,
    // 默认给一个已有令牌：绝大多数用例关心的是"请求发出去之后"。
    // 没有登录页了，请求层会先自动登录 —— 不预置令牌的话每个用例都得多等一次登录。
    // 专门测自动登录的用例自己 auth.clear() 就行。
    storage: { token: 'test-token' }
  }
  global.wx = {
    request: function (options) {
      state.requestOptions = options
      if (responder) {
        responder(options)
      }
    },
    uploadFile: function (options) {
      state.uploadOptions = options
      if (state.uploadResponder) {
        state.uploadResponder(options)
      }
    },
    requestSubscribeMessage: function (options) {
      state.subscribeOptions = options
      if (state.subscribeResponder) {
        state.subscribeResponder(options)
      } else {
        // 默认当成用户拒绝：不关心授权的用例也能继续跑完，不会卡在 Promise 上
        options.complete({})
      }
    },
    login: function (options) {
      state.loginOptions = options
      if (state.loginResponder) {
        state.loginResponder(options)
      } else {
        options.success({ code: 'wx-code' })
      }
    },
    showToast: function (options) {
      state.toast = options
    },
    showModal: function (options) {
      state.modal = options
    },
    navigateTo: function (options) {
      state.navigateUrl = options.url
    },
    redirectTo: function (options) {
      state.redirectUrl = options.url
    },
    switchTab: function (options) {
      state.switchTabUrl = options.url
    },
    setTabBarBadge: function (options) {
      state.tabBadge = options
    },
    removeTabBarBadge: function (options) {
      state.tabBadgeRemoved = options
    },
    reLaunch: function (options) {
      state.reLaunchUrl = options.url
    },
    stopPullDownRefresh: function () {},
    setStorageSync: function (key, value) {
      state.storage[key] = value
    },
    getStorageSync: function (key) {
      return state.storage[key] || ''
    },
    removeStorageSync: function (key) {
      delete state.storage[key]
    }
  }
  return state
}

/**
 * 加载一个页面模块，返回它的 Page 配置对象。
 */
function loadPage(relativePath) {
  let config = null
  global.Page = function (pageConfig) {
    config = pageConfig
  }
  const absolute = require.resolve(relativePath)
  delete require.cache[absolute]
  require(absolute)
  return config
}

/**
 * 造一个页面实例：把 Page 配置的 data 和方法绑到一个对象上。
 */
function instantiate(config, data) {
  const page = Object.assign({}, config)
  page.data = Object.assign({}, config.data, data || {})
  page.setData = function (patch) {
    page.data = Object.assign({}, page.data, patch)
  }
  return page
}

module.exports = {
  stubWx: stubWx,
  loadPage: loadPage,
  instantiate: instantiate
}
