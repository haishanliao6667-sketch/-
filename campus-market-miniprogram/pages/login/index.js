const api = require('../../utils/api.js');
const request = require('../../utils/request.js');

Page({
  data: {
    mode: 'login', // login | register
    account: '',
    password: '',
    phone: '',
    code: '',
    nickname: '',
    submitting: false,
    /** 开发态回显的验证码（后端 campus.sms.echo-code=true） */
    echoCode: '',
  },

  onAccountInput(e) {
    this.setData({ account: e.detail.value });
  },

  onPasswordInput(e) {
    this.setData({ password: e.detail.value });
  },

  onPhoneInput(e) {
    this.setData({ phone: e.detail.value });
  },

  onCodeInput(e) {
    this.setData({ code: e.detail.value });
  },

  onNicknameInput(e) {
    this.setData({ nickname: e.detail.value });
  },

  switchMode(e) {
    this.setData({ mode: e.currentTarget.dataset.mode, echoCode: '' });
  },

  /** 开发环境后端会把验证码直接回显，这里顺手填进去，省得去日志里找 */
  sendCode() {
    const phone = this.data.phone.trim();
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      wx.showToast({ title: '手机号格式不对', icon: 'none' });
      return;
    }
    api
      .sendCode(phone)
      .then((code) => {
        this.setData({ code: code || '', echoCode: code || '' });
        wx.showToast({ title: code ? '验证码已填入' : '验证码已发送', icon: 'none' });
      })
      .catch(() => {});
  },

  submit() {
    if (this.data.submitting) {
      return;
    }
    const isRegister = this.data.mode === 'register';
    if (isRegister) {
      this.doRegister();
    } else {
      this.doLogin();
    }
  },

  doLogin() {
    const { account, password } = this.data;
    if (!account.trim() || !password) {
      wx.showToast({ title: '账号和密码都要填', icon: 'none' });
      return;
    }
    this.setData({ submitting: true });
    api
      .login(account.trim(), password)
      .then((data) => {
        request.setToken(data.token);
        const app = getApp();
        app.globalData.user = data.user;
        app.refreshBadge();
        wx.showToast({ title: '登录成功', icon: 'success' });
        setTimeout(() => this.back(), 500);
      })
      .catch(() => {})
      .then(() => this.setData({ submitting: false }));
  },

  doRegister() {
    const { phone, code, password, nickname } = this.data;
    if (!phone.trim() || !code.trim() || !password || !nickname.trim()) {
      wx.showToast({ title: '注册信息要填完整', icon: 'none' });
      return;
    }
    this.setData({ submitting: true });
    api
      .register({ phone: phone.trim(), code: code.trim(), password, nickname: nickname.trim() })
      .then(() => api.login(phone.trim(), password))
      .then((data) => {
        request.setToken(data.token);
        const app = getApp();
        app.globalData.user = data.user;
        wx.showToast({ title: '注册成功', icon: 'success' });
        setTimeout(() => this.back(), 500);
      })
      .catch(() => {})
      .then(() => this.setData({ submitting: false }));
  },

  /** 有上一页就返回，否则回首页（避免从 tabBar 进来时退不出去） */
  back() {
    const pages = getCurrentPages();
    if (pages.length > 1) {
      wx.navigateBack();
    } else {
      wx.switchTab({ url: '/pages/feed/index' });
    }
  },
});
