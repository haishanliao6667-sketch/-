const config = require('../config.js');
const base = require('./base.js');

const TOKEN_KEY = 'campus_token';

/** 连接级失败的判定阈值：这么快就失败，说明压根没连上，重试是安全的 */
const FAST_FAIL_MS = 1500;

function getToken() {
  return wx.getStorageSync(TOKEN_KEY) || '';
}

function setToken(token) {
  if (token) {
    wx.setStorageSync(TOKEN_KEY, token);
  } else {
    wx.removeStorageSync(TOKEN_KEY);
  }
}

function isLoggedIn() {
  return Boolean(getToken());
}

function brief(host) {
  return String(host || '').replace(/^https?:\/\//, '');
}

/**
 * 统一请求封装。
 *
 * 后端返回体固定是 { code, message, data }，code=0 才算成功；
 * HTTP 401 / code=10002 表示未登录，这里统一清 token 并跳登录页。
 *
 * 关于「换地址重试」：电脑的局域网 IP 会变（校园网 DHCP），所以 config.js 里存了一组候选。
 * 连不上时会自动换下一个候选再试一次，成功后把它记下来。
 * 但 POST/PUT 这类写操作不能随便重试（可能重复下单），
 * 所以只有满足其一才重试：
 *   ① 是 GET（幂等，随便重试）；
 *   ② 失败得极快（< FAST_FAIL_MS），说明连接都没建立、请求没发出去。
 *
 * @param {object} options.silent 静默模式：不弹 toast、不跳登录页（用于游客浏览时探测）
 */
function request(method, path, data, options) {
  const opts = options || {};
  const upper = String(method || 'GET').toUpperCase();
  const hosts = base.hostsToTry();
  const header = { 'Content-Type': 'application/json; charset=utf-8' };
  const token = getToken();
  if (token) {
    header.Authorization = 'Bearer ' + token;
  }

  function attempt(index) {
    const host = hosts[index];
    const startedAt = Date.now();
    return new Promise((resolve, reject) => {
      wx.request({
        url: host + path,
        method,
        data,
        header,
        timeout: config.REQUEST_TIMEOUT || 8000,
        success(res) {
          // 这个地址是通的，记下来给下次用
          base.setBase(host);
          const body = res.data || {};
          if (res.statusCode === 401 || body.code === 10002) {
            setToken('');
            if (!opts.silent) {
              wx.showToast({ title: '请先登录', icon: 'none' });
              setTimeout(() => {
                wx.navigateTo({ url: '/pages/login/index' });
              }, 400);
            }
            reject(body);
            return;
          }
          if (body.code === 0) {
            resolve(body.data);
            return;
          }
          if (!opts.silent) {
            wx.showToast({ title: body.message || '请求失败', icon: 'none' });
          }
          reject(body);
        },
        fail(err) {
          const failedFast = Date.now() - startedAt < FAST_FAIL_MS;
          const hasNext = index + 1 < hosts.length;
          const canRetry = upper === 'GET' || failedFast;
          if (hasNext && canRetry) {
            attempt(index + 1).then(resolve, reject);
            return;
          }
          if (!hasNext) {
            // 全都不通：清掉缓存，下次从配置的第一项重新开始
            base.clearBase();
          }
          if (!opts.silent) {
            // 把目标地址放进提示里：真机上最难受的就是不知道它在连哪儿
            wx.showToast({ title: '连不上 ' + brief(host), icon: 'none' });
          }
          reject(err);
        },
      });
    });
  }

  return attempt(0);
}

module.exports = {
  get: (path, data, options) => request('GET', path, data, options),
  post: (path, data, options) => request('POST', path, data, options),
  put: (path, data, options) => request('PUT', path, data, options),
  del: (path, data, options) => request('DELETE', path, data, options),
  getToken,
  setToken,
  isLoggedIn,
  clearToken: () => setToken(''),
};
