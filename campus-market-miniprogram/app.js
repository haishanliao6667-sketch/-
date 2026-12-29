const request = require('./utils/request.js');
const api = require('./utils/api.js');

App({
  globalData: {
    /** 当前登录用户（来自 /users/me） */
    user: null,
    /** 底部红点：未读私信 + 未读通知 + 待处理好友申请 */
    badge: 0,
    /** 分开的明细，供「我的」页面按行显示 */
    badgeParts: { messages: 0, notifications: 0, friends: 0 },
  },

  onLaunch() {
    this.refreshUser().then(() => this.refreshBadge());
  },

  /** 拉一次自己的资料；未登录直接返回 null，不打扰用户 */
  refreshUser() {
    if (!request.isLoggedIn()) {
      this.globalData.user = null;
      return Promise.resolve(null);
    }
    return api
      .myProfile({ silent: true })
      .then((user) => {
        this.globalData.user = user;
        return user;
      })
      .catch(() => {
        request.clearToken();
        this.globalData.user = null;
        return null;
      });
  },

  /** 三个红点相加，任一接口失败都当 0，不影响主流程 */
  refreshBadge() {
    if (!request.isLoggedIn()) {
      this.globalData.badge = 0;
      return Promise.resolve(0);
    }
    // 防重入：启动 + 切页可能连续触发，别让三请求 × N 次把真机拖慢。
    // 但「正在刷新时又来一次」不能直接丢掉——记个 dirty，本轮结束后再刷一次，
    // 否则读完消息回到列表，红点会一直停在旧值上。
    if (this._badgeLoading) {
      this._badgeDirty = true;
      return Promise.resolve(this.globalData.badge);
    }
    this._badgeLoading = true;
    const safe = (promise) => promise.catch(() => 0);
    return Promise.all([
      safe(api.unreadMessages({ silent: true })),
      safe(api.unreadNotifications({ silent: true })),
      safe(api.pendingCount()),
    ])
      .then(([messages, notifications, requests]) => {
        const sum = (Number(messages) || 0) + (Number(notifications) || 0) + (Number(requests) || 0);
        this.globalData.badge = sum;
        // 分开存一份：「我的」页面每行显示各自的数，避免把总数挂在「私信」上造成误会
        this.globalData.badgeParts = {
          messages: Number(messages) || 0,
          notifications: Number(notifications) || 0,
          friends: Number(requests) || 0,
        };
        // tabBar 红点在第 3 个 tab（我的）；失败静默，不影响主流程
        if (sum > 0) {
          wx.setTabBarBadge({
            index: 2,
            text: sum > 99 ? '99+' : String(sum),
            fail: () => {},
          });
        } else {
          wx.removeTabBarBadge({ index: 2, fail: () => {} });
        }
        return sum;
      })
      .then((sum) => {
        this._badgeLoading = false;
        if (this._badgeDirty) {
          this._badgeDirty = false;
          return this.refreshBadge();
        }
        return sum;
      })
      .catch(() => {
        this._badgeLoading = false;
        return 0;
      });
  },

  /**
   * 需要登录的操作前调用。
   * 返回 false 表示已跳登录页，调用方直接 return 即可。
   */
  requireLogin() {
    if (request.isLoggedIn()) {
      return true;
    }
    wx.showToast({ title: '请先登录', icon: 'none' });
    setTimeout(() => {
      wx.navigateTo({ url: '/pages/login/index' });
    }, 300);
    return false;
  },
});
