const api = require('../../utils/api.js');
const { timeAgo } = require('../../utils/format.js');
const { fullUrl } = require('../../utils/image.js');

Page({
  data: {
    conversations: [],
    loading: false,
    loaded: false,
  },

  onShow() {
    if (!getApp().requireLogin()) {
      this.setData({ loading: false, loaded: true });
      return;
    }
    this.load();
  },

  onPullDownRefresh() {
    this.load().then(() => wx.stopPullDownRefresh());
  },

  load() {
    this.setData({ loading: true });
    return api
      .conversations()
      .then((list) => {
        // 顺带取一下待处理好友申请数，顶部入口显示红点
        api.pendingCount().then((n) => this.setData({ pendingFriend: Number(n) || 0 })).catch(() => {});
        return list;
      })
      .then((list) => {
        const rows = (list || []).map((c) => ({
          ...c,
          timeText: timeAgo(c.lastMsgTime),
          peerAvatar: fullUrl(c.peer && c.peer.avatarUrl),
        }));
        this.setData({ conversations: rows, loaded: true });
        // 顺手把红点刷新一下（进过会话列表说明刚看过消息）
        getApp().refreshBadge();
      })
      .catch(() => this.setData({ loaded: true }))
      .then(() => this.setData({ loading: false }));
  },

  openChat(e) {
    const index = e.currentTarget.dataset.index;
    const conv = this.data.conversations[index];
    if (!conv) {
      return;
    }
    const peer = conv.peer || {};
    wx.navigateTo({
      url:
        '/pages/chat/index?id=' + conv.id +
        '&peerId=' + (peer.id || 0) +
        '&peerName=' + encodeURIComponent(peer.nickname || '对方'),
    });
  },

  goFriends() {
    wx.navigateTo({ url: '/pages/friends/index' });
  },

  /** 长按会话：删除（只删自己这侧的可见性，对方那边还在） */
  onConversationLongPress(e) {
    const index = e.currentTarget.dataset.index;
    const conv = this.data.conversations[index];
    if (!conv) {
      return;
    }
    wx.showActionSheet({
      itemList: ['删除会话'],
      success: (res) => {
        if (res.tapIndex !== 0) {
          return;
        }
        wx.showModal({
          title: '删除会话',
          content: '删除后这个聊天会从列表里消失，对方那边不受影响。',
          confirmText: '删除',
          confirmColor: '#e64340',
          success: (modal) => {
            if (!modal.confirm) {
              return;
            }
            api
              .deleteConversation(conv.id)
              .then(() => {
                wx.showToast({ title: '已删除', icon: 'none' });
                this.load();
              })
              .catch(() => {});
          },
        });
      },
      // 用户取消也是 fail，不提示
      fail: () => {},
    });
  },
});
