const api = require('../../utils/api.js');
const { timeAgo, price } = require('../../utils/format.js');

const TITLES = { all: '全部订单', buyer: '我买到的', seller: '我卖出的' };

Page({
  data: {
    role: 'buyer',
    list: [],
    page: 1,
    size: 10,
    hasMore: true,
    loading: false,
    loaded: false,
  },

  onLoad(options) {
    // role：buyer / seller / all（通知里点订单会带 all，买卖双方都能看到自己那笔）
    const role = ['buyer', 'seller', 'all'].includes(options.role) ? options.role : 'buyer';
    this.setData({ role });
    wx.setNavigationBarTitle({ title: TITLES[role] });
    this.reload();
  },

  onShow() {
    const app = getApp();
    if (app.globalData.needRefreshOrders) {
      app.globalData.needRefreshOrders = false;
      this.reload();
    }
  },

  onPullDownRefresh() {
    this.reload().then(() => wx.stopPullDownRefresh());
  },

  onReachBottom() {
    if (this.data.loading || !this.data.hasMore) {
      return;
    }
    this.fetch(false);
  },

  switchRole(e) {
    const role = e.currentTarget.dataset.role;
    if (role === this.data.role) {
      return;
    }
    this.setData({ role });
    wx.setNavigationBarTitle({ title: TITLES[role] || '订单' });
    this.reload();
  },

  reload() {
    this.setData({ page: 1, list: [], hasMore: true, loaded: false });
    return this.fetch(true);
  },

  fetch(reset) {
    if (this.data.loading) {
      return Promise.resolve();
    }
    this.setData({ loading: true });
    const page = reset ? 1 : this.data.page;
    // role=all 时不传 role，后端会返回「我买到的 + 我卖出的」
    const params = { page, size: this.data.size };
    if (this.data.role !== 'all') {
      params.role = this.data.role;
    }
    return api
      .orders(params)
      .then((result) => {
        const incoming = (result.records || []).map((o) => ({
          ...o,
          timeText: timeAgo(o.createdAt),
          amountText: price(o.amount),
          statusClass:
            o.status === 2 ? 'tag-green' : (o.status === 3 || o.status === 4 ? 'tag-gray' : 'tag-red'),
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

  /** 卖家确认订单：待确认 → 待面交 */
  confirm(e) {
    const id = e.currentTarget.dataset.id;
    wx.showModal({
      title: '确认接单',
      content: '确认后订单进入「待面交」，请与买家约定时间地点。',
      confirmText: '确认',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .confirmOrder(id)
          .then(() => {
            wx.showToast({ title: '已确认', icon: 'success' });
            this.reload();
          })
          .catch(() => {});
      },
    });
  },

  /** 面交核销：卖家输入买家出示的 6 位核销码 */
  verify(e) {
    const id = e.currentTarget.dataset.id;
    wx.showModal({
      title: '面交核销',
      editable: true,
      placeholderText: '输入买家出示的 6 位核销码',
      confirmText: '核销',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        const code = (res.content || '').trim();
        if (!/^\d{6}$/.test(code)) {
          wx.showToast({ title: '核销码是 6 位数字', icon: 'none' });
          return;
        }
        api
          .verifyOrder(id, code)
          .then(() => {
            wx.showToast({ title: '核销成功', icon: 'success' });
            this.reload();
          })
          .catch(() => {});
      },
    });
  },

  /** 取消订单：买家卖家都能取消 */
  cancel(e) {
    const id = e.currentTarget.dataset.id;
    wx.showModal({
      title: '取消订单',
      content: '取消后商品会自动回到在售，确定取消吗？',
      confirmText: '取消订单',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .cancelOrder(id, '客户端取消')
          .then(() => {
            wx.showToast({ title: '已取消', icon: 'none' });
            this.reload();
          })
          .catch(() => {});
      },
    });
  },

  copyCode(e) {
    const code = e.currentTarget.dataset.code;
    wx.setClipboardData({ data: code });
  },

  review(e) {
    const index = e.currentTarget.dataset.index;
    const order = this.data.list[index];
    if (!order) {
      return;
    }
    const peer = this.data.role === 'buyer' ? order.seller : order.buyer;
    wx.navigateTo({
      url: '/pages/review/index?orderId=' + order.id +
        '&peerName=' + encodeURIComponent((peer && peer.nickname) || '对方') +
        '&itemTitle=' + encodeURIComponent(order.itemTitle || ''),
    });
  },

  openItem(e) {
    const id = e.currentTarget.dataset.id;
    if (!id) {
      return;
    }
    wx.navigateTo({ url: '/pages/item-detail/index?id=' + id });
  },
});
