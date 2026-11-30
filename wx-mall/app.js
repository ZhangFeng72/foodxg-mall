const { BASE } = require('./config')

App({
  globalData: {
    BASE
  },
  onLaunch() {
    const t = wx.getStorageSync('user_token')
    if (t) this.globalData.token = t
  }
})
