const api = require('../../utils/api.js');
const { timeAgo } = require('../../utils/format.js');

/**
 * 通知的跳转规则。
 *
 * 这里有两个容易搞混的字段，必须分清：
 *   type       —— 这条通知是「什么事」（1点赞 2评论 3@ 4关注 5好友申请 6订单 7审核 8系统）
 *   targetType —— 这条通知指向「什么对象」（1动态 2评论 3商品 4用户 5订单）
 *
 * 两套编号是独立的，数字会撞车。比如「认证通过」的 type=7、targetType=4（目标是这个用户），
 * 如果拿 targetType 去判断，就会莫名其妙跳到「好友」页 —— 这正是之前跳转全错的根因。
 * 所以一律**先看 type，再看 targetType**。
 *
 * 返回 null 表示「这条通知没有可跳的页面」：内容本身已经完整显示在列表里了。
 */
function resolveUrl(notification) {
  const type = notification.type;
  const targetType = notification.targetType;
  const id = notification.targetId;

  switch (type) {
    case 5: // 好友申请（含申请、对方同意、对方拒绝）
      return '/pages/friends/index';

    case 6: // 订单（下单、确认、完成、取消、超时、评价）
      return '/pages/orders/index?role=all';

    case 1: // 点赞
    case 2: // 评论 / 回复
    case 3: // @ 提及
      if (targetType === 1 && id) {
        return '/pages/post-detail/index?id=' + id;
      }
      if (targetType === 3 && id) {
        return '/pages/item-detail/index?id=' + id;
      }
      // targetType=2 是「评论被点赞」，后端只存了 commentId，
      // 客户端没法从 commentId 反推 postId，只能不跳。
      return null;

    case 4: // 关注：当前没有关注功能
    case 7: // 审核结果：跳不过去，内容已在列表里
    case 8: // 系统消息：同上
    default:
      return null;
  }
}

Page({
  data: {
    list: [],
    unread: 0,
    loading: false,
    loaded: false,
  },

  onShow() {
    if (!getApp().requireLogin()) {
      this.setData({ loaded: true });
      return;
    }
    this.load();
  },

  onPullDownRefresh() {
    this.load().then(() => wx.stopPullDownRefresh());
  },

  load() {
    this.setData({ loading: true });
    return Promise.all([
      api.notifications({ page: 1, size: 30 }).catch(() => ({ records: [] })),
      api.unreadNotifications({ silent: true }).catch(() => 0),
    ])
      .then(([page, unread]) => {
        this.setData({
          list: (page.records || []).map((n) => ({
            ...n,
            timeText: timeAgo(n.createdAt),
          })),
          unread: Number(unread) || 0,
          loaded: true,
        });
      })
      .catch(() => this.setData({ loaded: true }))
      .then(() => this.setData({ loading: false }));
  },

  markAllRead() {
    api
      .readNotifications([])
      .then(() => {
        wx.showToast({ title: '已全部标记', icon: 'none' });
        const list = this.data.list.map((n) => ({ ...n, read: true }));
        this.setData({ list, unread: 0 });
        const app = getApp();
        if (app && app.refreshBadge) {
          app.refreshBadge();
        }
      })
      .catch(() => {});
  },

  /** 点一条：先标这条已读，再按规则跳转 */
  openTarget(e) {
    const index = e.currentTarget.dataset.index;
    const noti = this.data.list[index];
    if (!noti) {
      return;
    }
    this.markOneRead(index, noti);

    const url = resolveUrl(noti);
    if (url) {
      wx.navigateTo({ url });
    }
    // 没有可跳页面时静默处理：内容已在卡片里，未读点会消失作为反馈
  },

  markOneRead(index, noti) {
    if (noti.read) {
      return;
    }
    api
      .readNotifications([noti.id])
      .then(() => {
        this.setData({
          ['list[' + index + '].read']: true,
          unread: Math.max(this.data.unread - 1, 0),
        });
        const app = getApp();
        if (app && app.refreshBadge) {
          app.refreshBadge();
        }
      })
      .catch(() => {});
  },
});
