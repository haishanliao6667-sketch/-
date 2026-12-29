/**
 * 图片地址解析。
 *
 * 数据库里统一存**相对路径**（`/uploads/2026/10/30/xxx.png`），
 * 显示的时候再拼上**当前生效的地址**（`utils/base.js`，会随 IP 变化自动切换）。
 * 这样换 IP、换域名、换机器都不用改数据。
 *
 * 老数据可能存的是绝对地址（`http://127.0.0.1:8090/...`），这里做兼容：
 * 已经是 http(s) 开头的就原样返回。
 */
const base = require('./base.js');

function fullUrl(value) {
  if (!value) {
    return '';
  }
  if (/^https?:\/\//i.test(value)) {
    return value;
  }
  return base.getBase() + (value.charAt(0) === '/' ? value : '/' + value);
}

/**
 * 把网络图片下到本地临时文件，返回本地路径。
 *
 * 用途：`<image src="http://...">` 在真机上由**原生加载器**直接去拉，
 * 不走小程序的调试代理；而 `wx.downloadFile` 是 JS API，真机调试时会走电脑代理。
 * 所以会出现「接口通、previewImage 能看、<image> 全灰」的怪现象。
 * 这里作为兜底：`<image>` 的 binderror 触发后，改用 downloadFile 下到本地再显示。
 */
function downloadToLocal(value) {
  return new Promise((resolve, reject) => {
    const url = fullUrl(value);
    if (!/^https?:\/\//i.test(url)) {
      reject(new Error('不是远程地址'));
      return;
    }
    wx.downloadFile({
      url,
      timeout: 15000,
      success(res) {
        if (res.statusCode === 200 && res.tempFilePath) {
          resolve(res.tempFilePath);
        } else {
          reject(new Error('下载失败 ' + res.statusCode));
        }
      },
      fail(err) {
        reject(err);
      },
    });
  });
}

module.exports = { fullUrl, downloadToLocal };
