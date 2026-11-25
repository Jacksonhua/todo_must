App({
  globalData: {
    userInfo: null
  }

  // 启动时**不做**登录跳转。
  //
  // `pages/login/login` 本来就是第一个页面，它在 onLoad 里自动登录、然后直接
  // switchTab 到首页。以前这里还有一句 `reLaunch` 到登录页，两个问题：
  //   1. 登录页自己已经在做，等于重复触发一次登录
  //   2. 从分享卡片冷启动直接进 `pages/accept/accept?code=xxx` 时，这句会把人
  //      拽到登录页，邀请码就丢了（accept 页自己会处理未登录）
})
