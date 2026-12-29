const api = require('../../utils/api.js');
const { fullUrl } = require('../../utils/image.js');

/** 黑名单：GET /blocks + DELETE /blocks/{id}（这两个接口之前一直没入口） */
Page({
  data: {
    list: [],
    loading: true,
    loaded: false,
  },

  onShow() {
    if (!getApp().requireLogin()) {
      this.setData({ loading: false, loaded: true });
      return;
    }
    this.load();
  },

  load() {
    this.setData({ loading: true });
    return api
      .blockList()
      .then((list) => {
        this.setData({
          list: (list || []).map((row) => ({ ...row, avatar: fullUrl(row.avatarUrl) })),
          loaded: true,
        });
      })
      .catch(() => this.setData({ loaded: true }))
      .then(() => this.setData({ loading: false }));
  },

  unblock(e) {
    const id = e.currentTarget.dataset.id;
    if (!id) {
      return;
    }
    api
      .unblock(id)
      .then(() => {
        wx.showToast({ title: '已解除', icon: 'none' });
        this.load();
      })
      .catch(() => {});
  },
});
