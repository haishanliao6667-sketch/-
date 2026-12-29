const api = require('../../utils/api.js');
const { timeAgo } = require('../../utils/format.js');

/** 我提交过的举报（后端 GET /reports/mine），让用户能看到处理进度 */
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

  onPullDownRefresh() {
    this.load().then(() => wx.stopPullDownRefresh());
  },

  load() {
    this.setData({ loading: true });
    return api
      .myReports({ page: 1, size: 30 })
      .then((page) => {
        this.setData({
          list: (page.records || []).map((r) => ({
            ...r,
            timeText: timeAgo(r.createdAt),
            handledText: timeAgo(r.handledAt),
          })),
          loaded: true,
        });
      })
      .catch(() => this.setData({ loaded: true }))
      .then(() => this.setData({ loading: false }));
  },
});
