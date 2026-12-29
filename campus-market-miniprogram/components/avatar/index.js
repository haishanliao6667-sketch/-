const { downloadToLocal } = require('../../utils/image.js');

/**
 * 头像组件。
 *
 * 为什么要单独做成组件：`<image>` 在真机上由原生加载器直接拉图，
 * 不走小程序 JS 通道，所以会出现「电脑能看、手机全灰、点开放大又能看」的现象。
 * 这里统一加一层兜底：加载失败就用 downloadFile 下到本地再显示，两处都失败才退成占位底色。
 *
 * 用法：<avatar src="{{avatarUrl}}" size="{{64}}" />
 *   src   可以是相对路径（/uploads/xxx）或绝对地址
 *   size  边长，单位 rpx，默认 64
 *   round 是否圆形，默认 true
 */
Component({
  properties: {
    src: { type: String, value: '' },
    size: { type: Number, value: 64 },
    round: { type: Boolean, value: true },
  },

  data: {
    realSrc: '',
    failed: false,
  },

  observers: {
    src(value) {
      this._retried = false;
      this.setData({ realSrc: value || '', failed: false });
    },
  },

  methods: {
    onError() {
      const src = this.data.realSrc;
      if (!src) {
        this.setData({ failed: true });
        return;
      }
      if (this._retried) {
        this.setData({ failed: true });
        return;
      }
      this._retried = true;
      downloadToLocal(src)
        .then((local) => this.setData({ realSrc: local }))
        .catch(() => this.setData({ failed: true }));
    },
  },
});
