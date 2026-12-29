/**
 * 发布页：一个页面两种模式
 *   mode=post  发动态（吐槽、求助、失物、日常）
 *   mode=item  发闲置
 *
 * 两种模式共用一套图片上传与提交骨架，差异只在字段上，
 * 这样比拆成两个页面少一半重复代码。
 */
const api = require('../../utils/api.js');
const upload = require('../../utils/upload.js');
const { fullUrl } = require('../../utils/image.js');

const CONDITIONS = [
  { value: 10, label: '全新' },
  { value: 9, label: '几乎全新' },
  { value: 8, label: '轻微使用' },
  { value: 7, label: '明显使用' },
  { value: 5, label: '能用就行' },
];

const TRADE_MODES = [
  { value: 0, label: '面交' },
  { value: 1, label: '自提' },
  { value: 2, label: '快递' },
  { value: 3, label: '都可' },
];

const MAX_IMAGES = 9;

Page({
  data: {
    mode: 'post',
    conditions: CONDITIONS,
    tradeModes: TRADE_MODES,
    categories: [],
    categoryIndex: -1,
    conditionIndex: 1,
    tradeModeIndex: 0,
    maxImages: MAX_IMAGES,
    // 表单
    title: '',
    content: '',
    price: '',
    originalPrice: '',
    images: [], // 已上传成功的 URL
    localImages: [], // 本地预览用，与 images 一一对应
    uploading: false,
    uploadText: '',
    submitting: false,
  },

  onLoad(options) {
    const mode = options.mode === 'item' ? 'item' : 'post';
    this.setData({ mode });
    wx.setNavigationBarTitle({ title: mode === 'item' ? '发布闲置' : '发动态' });
    this.loadCategories(mode);
  },

  /** 发动态 / 发闲置 切换：类目来源不同，切了就重新拉 */
  switchMode(e) {
    const mode = e.currentTarget.dataset.mode;
    if (mode === this.data.mode) {
      return;
    }
    this.setData({ mode, categoryIndex: -1, categories: [] });
    wx.setNavigationBarTitle({ title: mode === 'item' ? '发布闲置' : '发动态' });
    this.loadCategories(mode);
  },

  loadCategories(mode) {
    const loader = mode === 'item' ? api.itemCategories() : api.postCategories();
    loader
      .then((list) => this.setData({ categories: list || [] }))
      .catch(() => {});
  },

  onTitleInput(e) {
    this.setData({ title: e.detail.value });
  },

  onContentInput(e) {
    this.setData({ content: e.detail.value });
  },

  onPriceInput(e) {
    this.setData({ price: e.detail.value });
  },

  onOriginalPriceInput(e) {
    this.setData({ originalPrice: e.detail.value });
  },

  onCategoryChange(e) {
    this.setData({ categoryIndex: Number(e.detail.value) });
  },

  onConditionChange(e) {
    this.setData({ conditionIndex: Number(e.detail.value) });
  },

  onTradeModeChange(e) {
    this.setData({ tradeModeIndex: Number(e.detail.value) });
  },

  addImages() {
    const remain = MAX_IMAGES - this.data.images.length;
    if (remain <= 0) {
      wx.showToast({ title: '最多 ' + MAX_IMAGES + ' 张', icon: 'none' });
      return;
    }
    if (this.data.uploading) {
      return;
    }
    upload
      .pickImages(remain)
      .then((files) => {
        if (files.length === 0) {
          return null;
        }
        this.setData({ uploading: true, uploadText: '上传中 0/' + files.length });
        return upload.uploadMany(files, (done, total) => {
          this.setData({ uploadText: '上传中 ' + done + '/' + total });
        }).then((urls) => {
          // 本地图与远端 URL 一起入列，先看到图再等结果
          this.setData({
            images: this.data.images.concat(urls),
            localImages: this.data.localImages.concat(files.map((f) => f.path)),
          });
          if (urls.length < files.length) {
            wx.showToast({ title: '有图片未传成功', icon: 'none' });
          }
          return null;
        });
      })
      .catch(() => {})
      .then(() => this.setData({ uploading: false, uploadText: '' }));
  },

  removeImage(e) {
    const index = e.currentTarget.dataset.index;
    const images = this.data.images.slice();
    const localImages = this.data.localImages.slice();
    images.splice(index, 1);
    localImages.splice(index, 1);
    this.setData({ images, localImages });
  },

  previewImage(e) {
    // images 里存的是相对路径，预览要拼成完整地址
    const urls = this.data.images.map(fullUrl);
    const current = urls[e.currentTarget.dataset.index];
    wx.previewImage({ current, urls });
  },

  submit() {
    if (this.data.uploading) {
      wx.showToast({ title: '图片还在上传', icon: 'none' });
      return;
    }
    if (this.data.submitting) {
      return;
    }
    if (this.data.mode === 'item') {
      this.submitItem();
    } else {
      this.submitPost();
    }
  },

  submitPost() {
    const { categoryIndex, categories, content, title, images } = this.data;
    if (categoryIndex < 0) {
      wx.showToast({ title: '选个板块吧', icon: 'none' });
      return;
    }
    if (!content.trim()) {
      wx.showToast({ title: '说点什么吧', icon: 'none' });
      return;
    }
    this.setData({ submitting: true });
    api
      .createPost({
        categoryId: categories[categoryIndex].id,
        title: title.trim() || undefined,
        content: content.trim(),
        images,
      })
      .then(() => {
        getApp().globalData.needRefreshFeed = true;
        wx.showToast({ title: '发布成功', icon: 'success' });
        setTimeout(() => wx.navigateBack(), 600);
      })
      .catch(() => {})
      .then(() => this.setData({ submitting: false }));
  },

  submitItem() {
    const { categoryIndex, categories, title, content, price, originalPrice, images } = this.data;
    if (categoryIndex < 0) {
      wx.showToast({ title: '选个类目吧', icon: 'none' });
      return;
    }
    if (!title.trim()) {
      wx.showToast({ title: '填个标题吧', icon: 'none' });
      return;
    }
    if (!content.trim()) {
      wx.showToast({ title: '描述一下成色和情况', icon: 'none' });
      return;
    }
    const priceNum = Number(price);
    if (!price || Number.isNaN(priceNum) || priceNum < 0) {
      wx.showToast({ title: '价格填个数字', icon: 'none' });
      return;
    }
    this.setData({ submitting: true });
    api
      .createItem({
        categoryId: categories[categoryIndex].id,
        title: title.trim(),
        description: content.trim(),
        price: priceNum,
        originalPrice: originalPrice ? Number(originalPrice) : undefined,
        conditionLevel: CONDITIONS[this.data.conditionIndex].value,
        tradeMode: TRADE_MODES[this.data.tradeModeIndex].value,
        images,
      })
      .then((item) => {
        getApp().globalData.needRefreshItems = true;
        wx.showToast({
          title: item && item.status === 0 ? '已提交审核' : '发布成功',
          icon: 'success',
        });
        setTimeout(() => wx.navigateBack(), 600);
      })
      .catch(() => {})
      .then(() => this.setData({ submitting: false }));
  },
});
