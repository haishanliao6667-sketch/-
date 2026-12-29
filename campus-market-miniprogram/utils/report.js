/**
 * 举报入口（商品详情、动态详情共用）。
 *
 * 【坑】微信 `wx.showActionSheet` 的 `itemList` **最多 6 项**，
 * 传 7 项会直接失败，而且不写 `fail` 回调时完全没提示 ——
 * 表现就是「点了举报没反应」。所以这里固定 6 个理由，且必须带 fail 处理。
 */
const api = require('./api.js');

/** 与后端 ReportCreateRequest.reasonCode 对应：1广告 2诈骗 3色情 4违法 5辱骂 6侵权 9其他 */
const REASONS = ['广告 / 垃圾信息', '诈骗', '色情低俗', '违法违规', '辱骂攻击', '其他'];
const CODES = [1, 2, 3, 4, 5, 9];

/**
 * 弹出理由选择并提交举报。
 *
 * @param {number} targetType 1动态 2评论 3商品 4用户 5私信
 * @param {number} targetId
 * @returns {Promise<boolean>} 是否提交成功
 */
function reportTarget(targetType, targetId) {
  const app = getApp();
  if (!app || !app.requireLogin()) {
    return Promise.resolve(false);
  }
  if (!targetType || !targetId) {
    wx.showToast({ title: '举报对象缺失', icon: 'none' });
    return Promise.resolve(false);
  }

  return new Promise((resolve) => {
    wx.showActionSheet({
      itemList: REASONS,
      success(res) {
        api
          .report({ targetType, targetId, reasonCode: CODES[res.tapIndex] })
          .then(() => {
            wx.showToast({ title: '举报已提交', icon: 'none' });
            resolve(true);
          })
          .catch(() => resolve(false));
      },
      fail(err) {
        const message = (err && err.errMsg) || '';
        // 用户点了「取消」也走 fail，这种不提示
        if (message.indexOf('cancel') >= 0) {
          resolve(false);
          return;
        }
        wx.showToast({ title: '打开举报选项失败', icon: 'none' });
        console.warn('showActionSheet 失败：', err);
        resolve(false);
      },
    });
  });
}

module.exports = { reportTarget, REASONS, CODES };
