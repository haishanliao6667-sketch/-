const api = require('../../utils/api.js');

const TAGS = ['描述相符', '准时面交', '爽快', '态度好', '沟通顺畅'];

Page({
  data: {
    orderId: null,
    peerName: '对方',
    itemTitle: '',
    score: 5,
    stars: [1, 2, 3, 4, 5],
    tags: TAGS,
    picked: [],
    content: '',
    submitting: false,
  },

  onLoad(options) {
    this.setData({
      orderId: Number(options.orderId),
      peerName: decodeURIComponent(options.peerName || '对方'),
      itemTitle: decodeURIComponent(options.itemTitle || ''),
    });
    wx.setNavigationBarTitle({ title: '评价 ' + this.data.peerName });
  },

  pickScore(e) {
    this.setData({ score: Number(e.currentTarget.dataset.score) });
  },

  toggleTag(e) {
    const tag = e.currentTarget.dataset.tag;
    const picked = this.data.picked.slice();
    const index = picked.indexOf(tag);
    if (index >= 0) {
      picked.splice(index, 1);
    } else if (picked.length < 5) {
      picked.push(tag);
    }
    this.setData({ picked });
  },

  onContentInput(e) {
    this.setData({ content: e.detail.value });
  },

  submit() {
    if (!this.data.orderId) {
      wx.showToast({ title: '缺少订单信息', icon: 'none' });
      return;
    }
    if (this.data.submitting) {
      return;
    }
    this.setData({ submitting: true });
    api
      .createReview({
        orderId: this.data.orderId,
        score: this.data.score,
        content: this.data.content.trim() || undefined,
        tags: this.data.picked,
      })
      .then(() => {
        getApp().globalData.needRefreshOrders = true;
        wx.showToast({ title: '评价成功', icon: 'success' });
        setTimeout(() => wx.navigateBack(), 600);
      })
      .catch(() => {})
      .then(() => this.setData({ submitting: false }));
  },
});
