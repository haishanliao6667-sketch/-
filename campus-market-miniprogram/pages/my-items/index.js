const api = require('../../utils/api.js');
const { price } = require('../../utils/format.js');
const { fullUrl } = require('../../utils/image.js');

const STATUS_SOLD = 3;

/**
 * 我发布的全部闲置（「我的闲置」里的「查看全部」进这里）。
 *
 * 已售出（status=3）的不在这里显示 —— 那些去「我卖出的」订单里看更合适，
 * 混在一起会让人以为货还在手上。
 *
 * 后端 users/{id}/items 不支持按状态筛选，所以这里拿到后再过滤，
 * 过滤后不足一屏就继续拉下一页。
 */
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
      .myItems(this.userId, { page, size: this.data.size, excludeStatus: 3 })
      .then((result) => {
        const records = result.records || [];
        const visible = records.map((r) => ({
          ...r,
          priceText: price(r.price),
          cover: fullUrl(r.images && r.images[0]),
          canOff: r.status === 1 || r.status === 0,
          canOn: r.status === 4,
          canDelete: r.status !== 2,
        }));
        this.setData({
          list: reset ? visible : this.data.list.concat(visible),
          page,
          hasMore: records.length >= this.data.size,
          total: Number(result.total) || 0,
          loaded: true,
        });
      })
      .catch(() => this.setData({ loaded: true }))
      .then(() => this.setData({ loading: false }));
  },

  offShelf(e) {
    const { id, title } = e.currentTarget.dataset;
    wx.showModal({
      title: '下架商品',
      content: `下架后别人在集市里就看不到「${title}」了。`,
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api.offShelfItem(id).then(() => {
          wx.showToast({ title: '已下架', icon: 'none' });
          this.load(true);
        }).catch(() => {});
      },
    });
  },

  onShelf(e) {
    api.onShelfItem(e.currentTarget.dataset.id).then(() => {
      wx.showToast({ title: '已重新上架', icon: 'none' });
      this.load(true);
    }).catch(() => {});
  },

  deleteItem(e) {
    const { id, title } = e.currentTarget.dataset;
    wx.showModal({
      title: '删除商品',
      content: `确定删除「${title}」吗？已有交易记录的商品不能删除，只能下架。`,
      confirmText: '删除',
      confirmColor: '#e64340',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api.deleteItem(id).then(() => {
          wx.showToast({ title: '已删除', icon: 'none' });
          this.load(true);
        }).catch(() => {});
      },
    });
  },

  openItem(e) {
    wx.navigateTo({ url: '/pages/item-detail/index?id=' + e.currentTarget.dataset.id });
  },
});
