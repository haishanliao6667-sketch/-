const api = require('../../utils/api.js');
const request = require('../../utils/request.js');
const { timeAgo, price } = require('../../utils/format.js');
const { reportTarget } = require('../../utils/report.js');
const { fullUrl, downloadToLocal } = require('../../utils/image.js');

Page({
  data: {
    id: null,
    item: null,
    related: [],
    loading: true,
    relation: null,
    ordering: false,
  },

  onLoad(options) {
    const id = Number(options.id);
    this.setData({ id });
    this.load();
  },

  load() {
    this.setData({ loading: true });
    api
      .itemDetail(this.data.id)
      .then((item) => {
        this.setData({
          item: {
            ...item,
            priceText: price(item.price),
            originalPriceText: item.originalPrice ? price(item.originalPrice) : '',
            timeText: timeAgo(item.createdAt),
            sellerAvatar: fullUrl(item.seller && item.seller.avatarUrl),
            images: (item.images && item.images.length ? item.images : []).map(fullUrl),
          },
          loading: false,
        });
        // 关系接口需要登录；游客不查，避免"请先登录"的误提示
        if (request.isLoggedIn() && item.seller && !item.mine) {
          this.loadRelation(item.seller.id);
        }
        return api.itemRelated(this.data.id).catch(() => []);
      })
      .then((related) => {
        this.setData({
          related: (related || []).map((r) => ({
            ...r,
            priceText: price(r.price),
            cover: fullUrl(r.images && r.images[0]),
          })),
        });
      })
      .catch(() => this.setData({ loading: false }));
  },

  loadRelation(userId) {
    api
      .relation(userId)
      .then((relation) => this.setData({ relation }))
      .catch(() => {});
  },

  toggleWant() {
    const app = getApp();
    if (!app.requireLogin()) {
      return;
    }
    const item = this.data.item;
    const action = item.wanted ? api.unwantItem : api.wantItem;
    action(item.id)
      .then((count) => {
        this.setData({
          'item.wanted': !item.wanted,
          'item.wantCount': typeof count === 'number' ? count : item.wantCount,
        });
      })
      .catch(() => {});
  },

  order() {
    const app = getApp();
    if (!app.requireLogin()) {
      return;
    }
    const item = this.data.item;
    if (item.status !== 1) {
      wx.showToast({ title: item.statusText || '该商品不可下单', icon: 'none' });
      return;
    }
    if (this.data.ordering) {
      return;
    }
    wx.showModal({
      title: '确认下单',
      content: '平台只做信息撮合，不经手资金。下单后与卖家约时间地点面交。',
      confirmText: '确认下单',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        this.setData({ ordering: true });
        api
          .createOrder({ itemId: item.id })
          .then((order) => {
            wx.showToast({ title: '下单成功', icon: 'success' });
            this.setData({ 'item.status': 2, 'item.statusText': '已预订' });
            setTimeout(() => {
              wx.showModal({
                title: '订单已生成',
                content: '订单号 ' + order.orderNo + '，可在「我的-我买到的」查看核销码。',
                showCancel: false,
              });
            }, 500);
          })
          .catch(() => {})
          .then(() => this.setData({ ordering: false }));
      },
    });
  },

  chat() {
    const app = getApp();
    if (!app.requireLogin()) {
      return;
    }
    const seller = this.data.item.seller;
    const relation = this.data.relation;
    if (relation && relation.status === 'friend') {
      wx.showToast({ title: '私信页下一步再做', icon: 'none' });
      return;
    }
    wx.showModal({
      title: '先加好友',
      content: '私信需要先加对方为好友，是否发送好友申请？',
      confirmText: '发申请',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .friendRequest(seller.id, '想咨询一下你的闲置：' + this.data.item.title)
          .then(() => {
            wx.showToast({ title: '申请已发送', icon: 'success' });
            this.loadRelation(seller.id);
          })
          .catch(() => {});
      },
    });
  },

  previewImage(e) {
    const current = e.currentTarget.dataset.url;
    wx.previewImage({ current, urls: this.data.item.images });
  },

  /** 点作者进个人主页（catchtap，避免同时触发外层「打开详情」） */
  openUser(e) {
    const id = e.currentTarget.dataset.id;
    if (id) {
      wx.navigateTo({ url: '/pages/user-profile/index?id=' + id });
    }
  },
  /**
   * 真机上 <image> 由原生加载器直接拉图，不走 JS 通道，
   * 常见表现就是「电脑能看、手机全灰」。这里的兜底和列表页一致：
   * 失败一次就下载到本地再显示。
   */
  onGalleryError(e) {
    const index = e.currentTarget.dataset.index;
    const images = (this.data.item && this.data.item.images) || [];
    const target = images[index];
    if (!target || !/^https?:\/\//i.test(target)) {
      return;
    }
    downloadToLocal(target)
      .then((local) => {
        const next = this.data.item.images.slice();
        next[index] = local;
        this.setData({ 'item.images': next });
      })
      .catch(() => {});
  },

  /** 同类闲置的缩略图：同样先下到本地 */
  onRelatedError(e) {
    const index = e.currentTarget.dataset.index;
    const row = (this.data.related || [])[index];
    if (!row || !/^https?:\/\//i.test(row.cover || '')) {
      return;
    }
    downloadToLocal(row.cover)
      .then((local) => {
        this.setData({ ['related[' + index + '].cover']: local });
      })
      .catch(() => {});
  },

  /** 举报商品：理由选择后直接提交，管理后台会进举报队列 */
  report() {
    reportTarget(3, this.data.item.id);
  },

  openItem(e) {
    wx.redirectTo({ url: '/pages/item-detail/index?id=' + e.currentTarget.dataset.id });
  },
});
