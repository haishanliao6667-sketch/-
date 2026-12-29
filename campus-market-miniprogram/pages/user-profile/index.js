const api = require('../../utils/api.js');
const request = require('../../utils/request.js');
const { timeAgo } = require('../../utils/format.js');
const { fullUrl } = require('../../utils/image.js');

/**
 * 个人主页。
 *
 * 把后端早就提供、但一直没入口的三样东西接上：
 *   GET /users/{id}/profile   公开资料（含信用分、成交数、好评率）
 *   GET /users/{id}/reviews   收到的交易评价
 *   GET /friends/{id}/mutual  共同好友
 * 外加：发消息、加好友、拉黑/解除拉黑。
 */
Page({
  data: {
    userId: null,
    user: null,
    avatar: '',
    relation: null,
    mutual: [],
    reviews: [],
    isSelf: false,
    loading: true,
  },

  onLoad(options) {
    const userId = Number(options.id) || 0;
    if (!userId) {
      wx.showToast({ title: '缺少用户', icon: 'none' });
      this.setData({ loading: false });
      return;
    }
    this.setData({ userId });
    this.load();
  },

  load() {
    const id = this.data.userId;
    this.setData({ loading: true });
    Promise.all([
      api.userProfile(id),
      api.userReviews(id, { page: 1, size: 10 }).catch(() => ({ records: [] })),
      // 未登录时这两个会 401，静默降级
      request.isLoggedIn() ? api.mutual(id).catch(() => []) : Promise.resolve([]),
      request.isLoggedIn() ? api.relation(id).catch(() => null) : Promise.resolve(null),
    ])
      .then(([user, reviewPage, mutual, relation]) => {
        const me = getApp().globalData.user;
        // 库里存的是 0~1 的比值（如 1.0000 = 100%），必须换算成百分数再显示，
        // 否则 1.0 直接拼 % 就成了「1%」
        const rate = user.goodRate;
        const goodRateText = rate === null || rate === undefined
          ? '—'
          : Math.round(Number(rate) * 1000) / 10 + '%';
        this.setData({
          user,
          goodRateText,
          avatar: fullUrl(user.avatarUrl),
          isSelf: Boolean(me && me.id === user.id),
          mutual: (mutual || []).map((m) => ({ ...m, avatar: fullUrl(m.avatarUrl) })),
          relation,
          reviews: (reviewPage.records || []).map((r) => ({
            ...r,
            timeText: timeAgo(r.createdAt),
            fromAvatar: fullUrl(r.fromUser && r.fromUser.avatarUrl),
          })),
          loading: false,
        });
        wx.setNavigationBarTitle({ title: user.nickname || '个人主页' });
      })
      .catch(() => this.setData({ loading: false }));
  },

  /** 加好友：弹框让用户写一句话（微信 showModal 支持 editable） */
  addFriend() {
    if (!getApp().requireLogin()) {
      return;
    }
    wx.showModal({
      title: '加为好友',
      editable: true,
      placeholderText: '说一句话，通过率更高（可不填）',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .friendRequest(this.data.userId, (res.content || '').trim())
          .then(() => {
            wx.showToast({ title: '申请已发送', icon: 'none' });
            this.load();
          })
          .catch(() => {});
      },
    });
  },

  /** 发私信：直接进聊天页（没会话时按 peerId 新建） */
  chat() {
    if (!getApp().requireLogin()) {
      return;
    }
    const user = this.data.user;
    wx.navigateTo({
      url:
        '/pages/chat/index?peerId=' + this.data.userId +
        '&peerName=' + encodeURIComponent(user.nickname || '对方'),
    });
  },

  block() {
    if (!getApp().requireLogin()) {
      return;
    }
    wx.showModal({
      title: '拉黑',
      content: '拉黑后互相看不到对方的动态和商品，也无法私信。',
      confirmText: '拉黑',
      confirmColor: '#e64340',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .block(this.data.userId)
          .then(() => {
            wx.showToast({ title: '已拉黑', icon: 'none' });
            this.load();
          })
          .catch(() => {});
      },
    });
  },

  unblock() {
    api
      .unblock(this.data.userId)
      .then(() => {
        wx.showToast({ title: '已解除', icon: 'none' });
        this.load();
      })
      .catch(() => {});
  },

  /** 点共同好友进对方主页 */
  openUser(e) {
    const id = e.currentTarget.dataset.id;
    if (id && id !== this.data.userId) {
      wx.navigateTo({ url: '/pages/user-profile/index?id=' + id });
    }
  },

  previewAvatar() {
    if (this.data.avatar) {
      wx.previewImage({ urls: [this.data.avatar] });
    }
  },
});
