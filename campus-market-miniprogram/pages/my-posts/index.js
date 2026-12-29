const api = require('../../utils/api.js');
const { timeAgo, compactNumber } = require('../../utils/format.js');
const { fullUrl } = require('../../utils/image.js');

/** 我发布的动态（后端 GET /users/{id}/posts），支持查看与删除 */
Page({
  data: {
    list: [],
    page: 0,
    size: 20,
    hasMore: true,
    loading: false,
    loaded: false,
  },

  onLoad() {
    const user = getApp().globalData.user;
    if (!user) {
      wx.showToast({ title: '请先登录', icon: 'none' });
      this.setData({ loaded: true });
      return;
    }
    this.userId = user.id;
    this.load(true);
  },

  onShow() {
    // 从详情页删完回来要重新拉
    if (this._needReload) {
      this._needReload = false;
      this.load(true);
    }
  },

  onReachBottom() {
    this.load(false);
  },

  onPullDownRefresh() {
    this.load(true).then(() => wx.stopPullDownRefresh());
  },

  load(reset) {
    if (this.data.loading) {
      return Promise.resolve();
    }
    if (!reset && !this.data.hasMore) {
      return Promise.resolve();
    }
    this.setData({ loading: true });
    const page = reset ? 1 : this.data.page + 1;
    return api
      .userPosts(this.userId, { page, size: this.data.size })
      .then((result) => {
        const rows = (result.records || []).map((p) => ({
          ...p,
          timeText: timeAgo(p.createdAt),
          likeText: compactNumber(p.likeCount),
          commentText: compactNumber(p.commentCount),
          cover: fullUrl(p.images && p.images[0]),
        }));
        this.setData({
          list: reset ? rows : this.data.list.concat(rows),
          page,
          hasMore: rows.length >= this.data.size,
          loaded: true,
        });
      })
      .catch(() => this.setData({ loaded: true }))
      .then(() => this.setData({ loading: false }));
  },

  openPost(e) {
    this._needReload = true;
    wx.navigateTo({ url: '/pages/post-detail/index?id=' + e.currentTarget.dataset.id });
  },

  deletePost(e) {
    const { id } = e.currentTarget.dataset;
    wx.showModal({
      title: '删除动态',
      content: '删除后不可恢复，评论和点赞也会一并消失。',
      confirmText: '删除',
      confirmColor: '#e64340',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .deletePost(id)
          .then(() => {
            wx.showToast({ title: '已删除', icon: 'none' });
            this.load(true);
          })
          .catch(() => {});
      },
    });
  },
});
