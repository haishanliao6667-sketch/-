const api = require('../../utils/api.js');
const { timeAgo, price } = require('../../utils/format.js');
const { fullUrl, downloadToLocal } = require('../../utils/image.js');

const SORTS = [
  { key: 'new', label: '最新' },
  { key: 'want', label: '最想要' },
  { key: 'price_asc', label: '价格↑' },
  { key: 'price_desc', label: '价格↓' },
];

Page({
  data: {
    sorts: SORTS,
    sort: 'new',
    categories: [],
    categoryId: null,
    list: [],
    page: 1,
    size: 10,
    hasMore: true,
    loading: false,
    loaded: false,
    keyword: '',
  },

  onLoad() {
    api.itemCategories()
      .then((list) => this.setData({ categories: list || [] }))
      .catch(() => {});
    this.reload();
  },

  onShow() {
    // 从发布页回来：有新商品就刷一次
    const app = getApp();
    if (app.globalData.needRefreshItems) {
      app.globalData.needRefreshItems = false;
      this.reload();
    }
  },

  onPullDownRefresh() {
    this.reload().then(() => wx.stopPullDownRefresh());
  },

  onReachBottom() {
    this.loadMore();
  },

  onKeywordInput(e) {
    this.setData({ keyword: e.detail.value });
  },

  search() {
    this.reload();
  },

  pickCategory(e) {
    const id = e.currentTarget.dataset.id;
    const next = this.data.categoryId === id ? null : id;
    this.setData({ categoryId: next });
    this.reload();
  },

  pickSort(e) {
    const sort = e.currentTarget.dataset.sort;
    if (sort === this.data.sort) {
      return;
    }
    this.setData({ sort });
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
    const params = { page, size: this.data.size, sort: this.data.sort };
    if (this.data.categoryId) {
      params.categoryId = this.data.categoryId;
    }
    if (this.data.keyword.trim()) {
      params.keyword = this.data.keyword.trim();
    }
    return api
      .items(params)
      .then((result) => {
        const incoming = (result.records || []).map((item) => ({
          ...item,
          priceText: price(item.price),
          timeText: timeAgo(item.createdAt),
          cover: fullUrl(item.images && item.images[0]),
          statusClass: item.status === 1 ? 'tag-green' : 'tag-gray',
        }));
        this.setData({
          list: reset ? incoming : this.data.list.concat(incoming),
          page: page + 1,
          hasMore: Boolean(result.hasMore),
          loaded: true,
        });
      })
      .catch(() => this.setData({ loaded: true, hasMore: false }))
      .then(() => this.setData({ loading: false }));
  },

  openItem(e) {
    wx.navigateTo({ url: '/pages/item-detail/index?id=' + e.currentTarget.dataset.id });
  },

  goPublish() {
    if (!getApp().requireLogin()) {
      return;
    }
    wx.navigateTo({ url: '/pages/publish/index?mode=item' });
  },

  /** 图片加载失败：先试 downloadFile 下到本地，再不行才标记失败 */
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
});
