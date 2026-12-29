const api = require('../../utils/api.js');
const { timeAgo, compactNumber } = require('../../utils/format.js');
const { fullUrl, downloadToLocal } = require('../../utils/image.js');

const FLOWS = [
  { key: 'latest', label: '最新' },
  { key: 'campus', label: '同校' },
  { key: 'follow', label: '好友' },
  { key: 'recommend', label: '推荐' },
];

Page({
  data: {
    flows: FLOWS,
    flow: 'latest',
    list: [],
    page: 1,
    size: 10,
    hasMore: true,
    loading: false,
    loaded: false,
  },

  onLoad() {
    this.reload();
  },

  onShow() {
    // 从发布页回来：有新动态就刷一次
    const app = getApp();
    if (app.globalData.needRefreshFeed) {
      app.globalData.needRefreshFeed = false;
      this.reload();
    }
    this.setData({ loggedIn: Boolean(app.globalData.user) });
  },

  /** 点作者进个人主页（catchtap，避免同时触发外层「打开详情」） */
  openUser(e) {
    const id = e.currentTarget.dataset.id;
    if (id) {
      wx.navigateTo({ url: '/pages/user-profile/index?id=' + id });
    }
  },
  onPullDownRefresh() {
    this.reload().then(() => wx.stopPullDownRefresh());
  },

  onReachBottom() {
    this.loadMore();
  },

  switchFlow(e) {
    const flow = e.currentTarget.dataset.flow;
    if (flow === this.data.flow) {
      return;
    }
    this.setData({ flow });
    this.reload();
  },

  reload() {
    this.setData({ page: 1, list: [], hasMore: true, loaded: false });
    return this.fetch(true);
  },

  loadMore() {
    if (this.data.loading || !this.data.hasMore) {
      return;
    }
    this.fetch(false);
  },

  fetch(reset) {
    if (this.data.loading) {
      return Promise.resolve();
    }
    this.setData({ loading: true });
    const page = reset ? 1 : this.data.page;
    return api
      .feed({ flow: this.data.flow, page, size: this.data.size })
      .then((result) => {
        const incoming = (result.records || []).map((post) => ({
          ...post,
          authorAvatar: fullUrl(post.author && post.author.avatarUrl),
          timeText: timeAgo(post.createdAt),
          likeText: compactNumber(post.likeCount),
          commentText: compactNumber(post.commentCount),
          cover: fullUrl(post.images && post.images[0]),
          extraImageCount: post.images ? Math.max(post.images.length - 1, 0) : 0,
        }));
        this.setData({
          list: reset ? incoming : this.data.list.concat(incoming),
          page: page + 1,
          hasMore: Boolean(result.hasMore),
          loaded: true,
        });
      })
      .catch(() => {
        this.setData({ loaded: true, hasMore: false });
      })
      .then(() => this.setData({ loading: false }));
  },

  openPost(e) {
    const id = e.currentTarget.dataset.id;
    wx.navigateTo({ url: '/pages/post-detail/index?id=' + id });
  },

  toggleLike(e) {
    const id = e.currentTarget.dataset.id;
    if (!getApp().requireLogin()) {
      return;
    }
    const index = this.data.list.findIndex((item) => item.id === id);
    if (index < 0) {
      return;
    }
    const post = this.data.list[index];
    const action = post.liked ? api.unlike : api.like;
    action(1, id)
      .then((count) => {
        const patch = {};
        patch['list[' + index + '].liked'] = !post.liked;
        patch['list[' + index + '].likeCount'] = typeof count === 'number' ? count : post.likeCount;
        patch['list[' + index + '].likeText'] = compactNumber(
          typeof count === 'number' ? count : post.likeCount,
        );
        this.setData(patch);
      })
      .catch(() => {});
  },

  goPublish() {
    if (!getApp().requireLogin()) {
      return;
    }
    wx.navigateTo({ url: '/pages/publish/index?mode=post' });
  },

  goSearch() {
    wx.navigateTo({ url: '/pages/search/index' });
  },

  /**
   * 图片加载失败的处理：
   *   ① 先试 downloadFile 下到本地再显示（真机调试走代理，通常能成）
   *   ② 还不行才标记失败，显示「图片加载失败」
   * 保留图片区块，别让人以为这帖本来没图。
   */
  onImageError(e) {
    const id = e.currentTarget.dataset.id;
    const index = this.data.list.findIndex((row) => row.id === id);
    if (index < 0) {
      return;
    }
    const row = this.data.list[index];
    if (row.coverLocal) {
      this.setData({ ['list[' + index + '].coverError']: true });
      return;
    }
    downloadToLocal(row.cover)
      .then((local) => {
        this.setData({
          ['list[' + index + '].coverLocal']: local,
          ['list[' + index + '].coverError']: false,
        });
      })
      .catch(() => {
        this.setData({ ['list[' + index + '].coverError']: true });
      });
  },

  openLogin() {
    wx.navigateTo({ url: '/pages/login/index' });
  },
});
