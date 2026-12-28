// Codex 辅助实现。请求路径、版本和凭据在逻辑层拼装，不进入页面渲染数据。
const config = require('../config')

function checkOrigin(origin, version) {
  const loopback = /^http:\/\/(127\.0\.0\.1|localhost)(:\d{1,5})?$/.test(origin)
  if (loopback && version === 'develop') return origin
  if (!/^https:\/\/[a-z0-9.-]+(:\d{1,5})?$/i.test(origin)) {
    throw new Error('INVALID_ORIGIN')
  }
  return origin
}

function request(session, path, data) {
  const method = path === 'state' ? 'GET' : path === 'sessions/current' ? 'DELETE' : 'POST'
  const header = { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' }
  if (session.token) header.Authorization = 'Bearer ' + session.token
  return new Promise((resolve, reject) => {
    const version = wx.getAccountInfoSync ? wx.getAccountInfoSync().miniProgram.envVersion : 'develop'
    const origin = checkOrigin(config.apiOrigin, version)
    session.task = wx.request({
      url: origin + '/api/v1/triage/' + path,
      timeout: 24000,
      method, header, data,
      success(res) {
        if (res.statusCode === (method === 'DELETE' ? 204 : 200)) resolve(res.data)
        else reject({ status: res.statusCode, code: res.data && res.data.code })
      },
      fail() { reject(new Error('NETWORK')) },
    })
  })
}

function messageFor(err) {
  if (err.message === 'INVALID_ORIGIN') return '请先配置可用的 HTTPS 导诊服务地址。'
  if (err.status === 429) return '当前请求较多，请稍后再试。'
  if ([502, 503, 504].includes(err.status)) return 'AI 导诊暂不可用，请稍后重试。'
  if (err.code === 'UNKNOWN_SYMPTOM') return '未能识别模拟症状，请试试下方示例。'
  if (err.code === 'MISSING_INPUT') return '请按提示补充持续时间或伴随情况。'
  if (err.status === 400 || err.status === 422) return '请核对当前选择或模拟描述，不要填写个人信息。'
  return '未能完成这一步，请检查网络后重试。'
}

module.exports = { request, checkOrigin, messageFor }
