/**
 * 小程序接口地址配置
 *
 * ENV 说明：
 *   'local' —— 本机后端（http://127.0.0.1:8080），需在微信开发者工具里勾选
 *              「不校验合法域名、web-view（业务域名）、TLS 版本以及 HTTPS 证书」
 *   'prod'  —— 部署后的公网地址，必须是 HTTPS，且要在微信公众平台
 *              「开发管理 → 开发设置 → 服务器域名」里把该域名加入 request 合法域名
 */
const ENV = 'local'

const HOSTS = {
  local: 'http://127.0.0.1:8080',
  // 部署上线后把这里改成你的真实域名（Render 形如 https://foodxg-mall.onrender.com）
  prod: 'https://foodxg-mall.onrender.com'
}

module.exports = {
  ENV,
  BASE: HOSTS[ENV] || HOSTS.local,
  HOSTS
}
