import axios from 'axios'
import { ref } from 'vue'
import { showToast } from 'vant'

export const cartCount = ref(0)

const http = axios.create({ baseURL: '', timeout: 20000 })

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('user_token')
  if (token) {
    // 用户端令牌头名固定为 authentication，多余的 token 头会让后端拦截器读到错误的值
    config.headers.authentication = token
  }
  return config
})

http.interceptors.response.use(
  (resp) => {
    const data = resp.data
    if (data && data.code === 1) return data.data
    const msg = (data && data.msg) || '操作失败'
    showToast(msg)
    return Promise.reject(new Error(msg))
  },
  async (err) => {
    const status = err.response && err.response.status
    const config = err.config || {}
    // 令牌失效：清掉本地令牌后自动重登一次再重试，避免页面卡在"登录已失效"
    if (status === 401 && !config.__retried) {
      localStorage.removeItem('user_token')
      config.__retried = true
      try {
        await ensureLogin()
        config.headers = { ...(config.headers || {}), authentication: localStorage.getItem('user_token') }
        return http.request(config)
      } catch (e) {
        // 重登失败则按普通错误提示
      }
    }
    showToast(status === 401 ? '登录已失效，请刷新重试' : '网络异常，请稍后重试')
    return Promise.reject(err)
  }
)

let loginTask = null

/**
 * 每个浏览器一个稳定的"开发身份"。
 * 之前写死 code=dev_h5_local，导致所有访问者共用同一个账号（共享购物车、能看到别人的历史订单）。
 * 现在按浏览器生成随机后缀并持久化，各自独立。
 */
function devCode() {
  const KEY = 'dev_login_code'
  let code = localStorage.getItem(KEY)
  if (!code) {
    const rand = Math.random().toString(36).slice(2, 10) + Date.now().toString(36)
    code = 'dev_h5_' + rand
    localStorage.setItem(KEY, code)
  }
  return code
}

/**
 * 本地/演示登录：code 以 dev_ 开头时，后端在开启 sky.dev-login.enabled 的情况下直接放行并生成 openid。
 * 未开启免登录时这里会失败，页面应提示用户改用小程序真实微信登录。
 */
export function ensureLogin() {
  if (localStorage.getItem('user_token')) return Promise.resolve()
  if (loginTask) return loginTask
  loginTask = http
    .post('/user/user/login', { code: devCode() })
    .then((data) => {
      localStorage.setItem('user_token', data.token)
      localStorage.setItem('user_id', String(data.id))
      return data
    })
    .finally(() => {
      loginTask = null
    })
  return loginTask
}

export async function refreshCartCount() {
  try {
    const list = await http.get('/user/shoppingCart/list')
    cartCount.value = (list || []).reduce((sum, item) => sum + Number(item.number || 0), 0)
  } catch (e) {
    cartCount.value = 0
  }
}

export default http
