const api = require('../../utils/api.js');
const request = require('../../utils/request.js');
const { price } = require('../../utils/format.js');
const { fullUrl } = require('../../utils/image.js');

/**
 * 商品状态（与后端 ItemService 保持一致）：
 *   0 待审  1 在售  2 已预订  3 已售出  4 已下架  5 违规下架
 */
const STATUS_ON_SALE = 1;
const STATUS_RESERVED = 2;
const STATUS_SOLD = 3;
const STATUS_OFF = 4;
const STATUS_PENDING = 0;

/** 列表行：算好价格文案、封面和可用的操作按钮 */
function toRow(item) {
  const status = item.status;
  return {
    ...item,
    priceText: price(item.price),
    cover: fullUrl(item.images && item.images[0]),
    // 在售 / 待审可以下架；已下架可以重新上架；已预订、已售出、违规下架都不行
    canOff: status === STATUS_ON_SALE || status === STATUS_PENDING,
    canOn: status === STATUS_OFF,
    // 已预订/已售出的都挂着订单，后端不允许删除，这里干脆不显示
    canDelete: status !== STATUS_RESERVED && status !== STATUS_SOLD,
  };
}

Page({
  data: {
    loggedIn: false,
    user: null,
    avatarFull: '',
    myItems: [],
    loading: false,
    badge: 0,
    msgUnread: 0,
    notiUnread: 0,
    friendUnread: 0,
  },

  onShow() {
    const app = getApp();
    const loggedIn = request.isLoggedIn();
    this.setData({ loggedIn, badge: app.globalData.badge || 0 });
    if (loggedIn) {
      app
        .refreshUser()
        .then((user) => {
          if (user) {
            this.setData({ user, loggedIn: true, avatarFull: fullUrl(user.avatarUrl) });
            this.loadMyItems(user.id);
            this.loadPostTotal(user.id);
          } else {
            this.setData({ loggedIn: false, user: null });
          }
        })
        .catch(() => {});
    } else {
      this.setData({ user: null, myItems: [] });
    }
    // 进「我的」时顺手刷一次红点，避免读完消息回来数字还挂着
    app.refreshBadge().then((badge) => {
      const parts = app.globalData.badgeParts || { messages: 0, notifications: 0, friends: 0 };
      this.setData({
        badge,
        msgUnread: parts.messages,
        notiUnread: parts.notifications,
        friendUnread: parts.friends,
      });
    });
  },

  loadMyItems(userId) {
    this.setData({ loading: true });
    api
      // excludeStatus=3：后端直接排除「已售出」，total 就是真实在售+待审+已下架的数量
      .myItems(userId, { page: 1, size: 6, excludeStatus: 3 })
      .then((result) => {
        this.setData({
          myItems: (result.records || []).map(toRow),
          myItemTotal: Number(result.total) || 0,
        });
      })
      .catch(() => {})
      .then(() => this.setData({ loading: false }));
  },

  /* ---------------- 商品管理：下架 / 重新上架 / 删除 ---------------- */

  offShelfItem(e) {
    const { id, title } = e.currentTarget.dataset;
    wx.showModal({
      title: '下架商品',
      content: `下架后别人在集市里就看不到「${title}」了，可以随时重新上架。`,
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .offShelfItem(id)
          .then(() => {
            wx.showToast({ title: '已下架', icon: 'none' });
            this.reloadAfterAction();
          })
          .catch(() => {});
      },
    });
  },

  onShelfItem(e) {
    const id = e.currentTarget.dataset.id;
    api
      .onShelfItem(id)
      .then(() => {
        wx.showToast({ title: '已重新上架', icon: 'none' });
        this.reloadAfterAction();
      })
      .catch(() => {});
  },

  deleteItem(e) {
    const { id, title } = e.currentTarget.dataset;
    wx.showModal({
      title: '删除商品',
      content: `确定删除「${title}」吗？删除后不可恢复。已有交易记录的商品不能删除，只能下架。`,
      confirmText: '删除',
      confirmColor: '#e64340',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .deleteItem(id)
          .then(() => {
            wx.showToast({ title: '已删除', icon: 'none' });
            this.reloadAfterAction();
          })
          .catch(() => {});
      },
    });
  },

  /** 操作完刷新商品列表 + 用户统计（删除会改变「共 N 件」） */
  reloadAfterAction() {
    const app = getApp();
    app
      .refreshUser()
      .then((user) => {
        if (user) {
          this.setData({ user, avatarFull: fullUrl(user.avatarUrl) });
        }
      })
      .catch(() => {});
    this.loadMyItems(this.data.user.id);
  },

  goLogin() {
    wx.navigateTo({ url: '/pages/login/index' });
  },

  goOrders(e) {
    const role = e.currentTarget.dataset.role === 'seller' ? 'seller' : 'buyer';
    wx.navigateTo({ url: '/pages/orders/index?role=' + role });
  },

  goMessages() {
    wx.navigateTo({ url: '/pages/messages/index' });
  },

  goFriends() {
    wx.navigateTo({ url: '/pages/friends/index' });
  },

  goNotifications() {
    wx.navigateTo({ url: '/pages/notifications/index' });
  },

  goVerify() {
    wx.navigateTo({ url: '/pages/verify/index' });
  },

  /** 头像下面的五个小栏目各自跳转 */
  goStat(e) {
    const key = e.currentTarget.dataset.key;
    if (key === 'credit') {
      wx.navigateTo({ url: '/pages/user-profile/index?id=' + this.data.user.id });
    } else if (key === 'posts') {
      wx.navigateTo({ url: '/pages/my-posts/index' });
    } else if (key === 'items') {
      wx.navigateTo({ url: '/pages/my-items/index' });
    } else if (key === 'friends') {
      wx.navigateTo({ url: '/pages/friends/index' });
    } else if (key === 'deals') {
      wx.navigateTo({ url: '/pages/orders/index?role=all' });
    }
  },

  /** 动态总数：和「我发布的动态」列表用同一个接口，保证数字一致 */
  loadPostTotal(userId) {
    api
      .userPosts(userId, { page: 1, size: 1 })
      .then((page) => this.setData({ postTotal: Number(page.total) || 0 }))
      .catch(() => {});
  },

  goMyItems() {
    wx.navigateTo({ url: '/pages/my-items/index' });
  },

  goMyReports() {
    wx.navigateTo({ url: '/pages/my-reports/index' });
  },

  goBlocked() {
    wx.navigateTo({ url: '/pages/blocked/index' });
  },

  goEditProfile() {
    wx.navigateTo({ url: '/pages/profile-edit/index' });
  },

  openItem(e) {
    wx.navigateTo({ url: '/pages/item-detail/index?id=' + e.currentTarget.dataset.id });
  },

  /** 还没做的页面统一给个明确提示，不要装作点了没反应 */
  todo(e) {
    const label = e.currentTarget.dataset.label || '该功能';
    wx.showToast({ title: label + '页面下一步再做', icon: 'none' });
  },

  logout() {
    wx.showModal({
      title: '退出登录',
      content: '确定要退出吗？退出后仍可浏览，但发布与交易需要重新登录。',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        request.clearToken();
        const app = getApp();
        app.globalData.user = null;
        app.globalData.badge = 0;
        wx.removeTabBarBadge({ index: 2, fail: () => {} });
        this.setData({ loggedIn: false, user: null, myItems: [] });
        wx.showToast({ title: '已退出', icon: 'none' });
      },
    });
  },
});
