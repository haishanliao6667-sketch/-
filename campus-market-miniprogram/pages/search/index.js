const api = require('../../utils/api.js');
const { fullUrl } = require('../../utils/image.js');

const TYPES = [
  { key: 'all', label: '全部' },
  { key: 'post', label: '动态' },
  { key: 'item', label: '商品' },
  { key: 'user', label: '用户' },
];

Page({
  data: {
    types: TYPES,
    type: 'all',
    keyword: '',
    hits: [],
    total: 0,
    postCount: 0,
    itemCount: 0,
    userCount: 0,
    searching: false,
    searched: false,
  },

  onLoad(options) {
    if (options.keyword) {
      this.setData({ keyword: decodeURIComponent(options.keyword) });
      this.doSearch();
    }
  },

  onKeywordInput(e) {
    this.setData({ keyword: e.detail.value });
  },

  pickType(e) {
    const type = e.currentTarget.dataset.type;
    if (type === this.data.type) {
      return;
    }
    this.setData({ type });
    if (this.data.keyword.trim()) {
      this.doSearch();
    }
  },

  doSearch() {
    const keyword = this.data.keyword.trim();
    if (!keyword) {
      wx.showToast({ title: '输入关键词', icon: 'none' });
      return;
    }
    this.setData({ searching: true });
    api
      .search({ keyword, type: this.data.type, limit: 15 })
      .then((result) => {
        this.setData({
          hits: (result.hits || []).map((h) => ({ ...h, cover: fullUrl(h.cover) })),
          total: result.total || 0,
          postCount: result.postCount || 0,
          itemCount: result.itemCount || 0,
          userCount: result.userCount || 0,
          searched: true,
        });
      })
      .catch(() => this.setData({ searched: true }))
      .then(() => this.setData({ searching: false }));
  },

  openHit(e) {
    const index = e.currentTarget.dataset.index;
    const hit = this.data.hits[index];
    if (!hit) {
      return;
    }
    if (hit.type === 'post') {
      wx.navigateTo({ url: '/pages/post-detail/index?id=' + hit.id });
    } else if (hit.type === 'item') {
      wx.navigateTo({ url: '/pages/item-detail/index?id=' + hit.id });
    } else if (hit.type === 'user') {
      this.addFriend(hit);
    }
  },

  addFriend(hit) {
    if (!getApp().requireLogin()) {
      return;
    }
    wx.showModal({
      title: '加好友',
      content: '向「' + hit.title + '」发送好友申请？',
      confirmText: '发送',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .friendRequest(hit.id, '在搜索里看到你')
          .then(() => wx.showToast({ title: '申请已发送', icon: 'success' }))
          .catch(() => {});
      },
    });
  },
});
