const api = require('../../utils/api.js');
const { timeAgo } = require('../../utils/format.js');
const { fullUrl } = require('../../utils/image.js');

Page({
  data: {
    tab: 'friends', // friends | requests
    friends: [],
    requests: [],
    pending: 0,
    loading: false,
    loaded: false,
  },

  onShow() {
    if (!getApp().requireLogin()) {
      this.setData({ loaded: true });
      return;
    }
    this.loadAll();
  },

  onPullDownRefresh() {
    this.loadAll().then(() => wx.stopPullDownRefresh());
  },

  switchTab(e) {
    this.setData({ tab: e.currentTarget.dataset.tab });
  },

  loadAll() {
    this.setData({ loading: true });
    return Promise.all([
      api.friends({ size: 50 }).catch(() => ({ records: [] })),
      api.friendRequests('in', 0).catch(() => ({ records: [] })),
    ])
      .then(([friendPage, requestPage]) => {
        this.setData({
          friends: (friendPage.records || []).map((f) => ({ ...f, avatar: fullUrl(f.avatarUrl) })),
          requests: (requestPage.records || []).map((r) => ({
            ...r,
            timeText: timeAgo(r.createdAt),
            fromAvatar: fullUrl(r.fromUser && r.fromUser.avatarUrl),
          })),
          pending: (requestPage.records || []).length,
          loaded: true,
        });
      })
      .catch(() => this.setData({ loaded: true }))
      .then(() => this.setData({ loading: false }));
  },

  accept(e) {
    const id = e.currentTarget.dataset.id;
    api
      .acceptFriend(id)
      .then(() => {
        wx.showToast({ title: '已添加', icon: 'success' });
        this.loadAll();
      })
      .catch(() => {});
  },

  reject(e) {
    const id = e.currentTarget.dataset.id;
    wx.showModal({
      title: '拒绝申请',
      content: '确定不添加对方为好友吗？',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .rejectFriend(id)
          .then(() => {
            wx.showToast({ title: '已拒绝', icon: 'none' });
            this.loadAll();
          })
          .catch(() => {});
      },
    });
  },

  /** 点好友 → 进聊天（没有会话时聊天页会在第一条消息发出后自动建会话） */
  openChat(e) {
    const index = e.currentTarget.dataset.index;
    const friend = this.data.friends[index];
    if (!friend) {
      return;
    }
    wx.navigateTo({
      url: '/pages/chat/index?peerId=' + friend.userId +
        '&peerName=' + encodeURIComponent(friend.displayName || friend.nickname),
    });
  },

  removeFriend(e) {
    const index = e.currentTarget.dataset.index;
    const friend = this.data.friends[index];
    if (!friend) {
      return;
    }
    wx.showModal({
      title: '删除好友',
      content: '删除后对方将从你的好友列表消失，确定吗？',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .removeFriend(friend.userId)
          .then(() => {
            wx.showToast({ title: '已删除', icon: 'none' });
            this.loadAll();
          })
          .catch(() => {});
      },
    });
  },

  goBlockList() {
    wx.showToast({ title: '黑名单页下一步再做', icon: 'none' });
  },
});
