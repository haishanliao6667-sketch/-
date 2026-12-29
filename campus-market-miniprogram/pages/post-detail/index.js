const api = require('../../utils/api.js');
const { timeAgo } = require('../../utils/format.js');
const { reportTarget } = require('../../utils/report.js');
const { fullUrl, downloadToLocal } = require('../../utils/image.js');

Page({
  data: {
    id: null,
    post: null,
    comments: [],
    loading: true,
    commentText: '',
    sending: false,
    /** 当前用户 id，用来判断「这条动态是不是我发的」（作者才显示删除） */
    myId: null,
    isAuthor: false,
  },

  onLoad(options) {
    this.setData({ id: Number(options.id) });
    this.load();
    // 拿到自己的 id，用于显示「删除」；没有登录就保持 false
    const app = getApp();
    if (app && app.refreshUser) {
      app
        .refreshUser()
        .then((user) => {
          if (!user) {
            return;
          }
          this.setData({
            myId: user.id,
            isAuthor: Boolean(this.data.post && this.data.post.author && this.data.post.author.id === user.id),
          });
        })
        .catch(() => {});
    }
  },

  load() {
    this.setData({ loading: true });
    Promise.all([
      api.postDetail(this.data.id),
      api.comments(this.data.id, { page: 1, size: 20 }).catch(() => ({ records: [] })),
    ])
      .then(([post, page]) => {
        this.setData({
          post: {
            ...post,
            timeText: timeAgo(post.createdAt),
            authorAvatar: fullUrl(post.author && post.author.avatarUrl),
            images: (post.images || []).map(fullUrl),
          },
          isAuthor: Boolean(this.data.myId && post.author && post.author.id === this.data.myId),
          comments: (page.records || []).map((c) => ({
            ...c,
            timeText: timeAgo(c.createdAt),
            authorAvatar: fullUrl(c.author && c.author.avatarUrl),
          })),
          loading: false,
        });
      })
      .catch(() => this.setData({ loading: false }));
  },

  /** 点作者进个人主页（catchtap，避免同时触发外层「打开详情」） */
  openUser(e) {
    const id = e.currentTarget.dataset.id;
    if (id) {
      wx.navigateTo({ url: '/pages/user-profile/index?id=' + id });
    }
  },
  /** 作者删除自己的动态 */
  deletePost() {
    const post = this.data.post;
    if (!post) {
      return;
    }
    wx.showModal({
      title: '删除动态',
      content: '删除后不可恢复，评论和点赞也会一并消失。确定删除吗？',
      confirmText: '删除',
      confirmColor: '#e64340',
      success: (res) => {
        if (!res.confirm) {
          return;
        }
        api
          .deletePost(post.id)
          .then(() => {
            // 让信息流下次显示时重新拉，别留着已删的那条
            const app = getApp();
            if (app && app.globalData) {
              app.globalData.needRefreshFeed = true;
            }
            wx.showToast({ title: '已删除', icon: 'none' });
            setTimeout(() => wx.navigateBack(), 500);
          })
          .catch(() => {});
      },
    });
  },

  toggleLike() {
    if (!getApp().requireLogin()) {
      return;
    }
    const post = this.data.post;
    const action = post.liked ? api.unlike : api.like;
    action(1, post.id)
      .then((count) => {
        this.setData({
          'post.liked': !post.liked,
          'post.likeCount': typeof count === 'number' ? count : post.likeCount,
        });
      })
      .catch(() => {});
  },

  onCommentInput(e) {
    this.setData({ commentText: e.detail.value });
  },

  sendComment() {
    if (!getApp().requireLogin()) {
      return;
    }
    const content = this.data.commentText.trim();
    if (!content) {
      wx.showToast({ title: '说点什么吧', icon: 'none' });
      return;
    }
    if (this.data.sending) {
      return;
    }
    this.setData({ sending: true });
    api
      .addComment(this.data.id, { content, parentId: 0 })
      .then((comment) => {
        this.setData({
          comments: [{ ...comment, timeText: timeAgo(comment.createdAt), authorAvatar: fullUrl(comment.author && comment.author.avatarUrl) }].concat(this.data.comments),
          commentText: '',
          'post.commentCount': (this.data.post.commentCount || 0) + 1,
        });
        wx.showToast({ title: '评论成功', icon: 'success' });
      })
      .catch(() => {})
      .then(() => this.setData({ sending: false }));
  },

  previewImage(e) {
    wx.previewImage({ current: e.currentTarget.dataset.url, urls: this.data.post.images });
  },

  /**
   * 详情页图片也做同样兜底：原生 <image> 拉不到就 downloadFile 下到本地再显示。
   * 直接把 images[i] 换成本地路径，避免再触发一次失败。
   */
  onImageError(e) {
    const index = e.currentTarget.dataset.index;
    const images = (this.data.post && this.data.post.images) || [];
    const target = images[index];
    if (!target || !/^https?:\/\//i.test(target)) {
      return;
    }
    downloadToLocal(target)
      .then((local) => {
        const next = this.data.post.images.slice();
        next[index] = local;
        this.setData({ 'post.images': next });
      })
      .catch(() => {});
  },

  /** 举报动态 */
  report() {
    reportTarget(1, this.data.post.id);
  },
});
