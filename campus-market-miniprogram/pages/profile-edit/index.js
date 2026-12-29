const api = require('../../utils/api.js');
const upload = require('../../utils/upload.js');
const { fullUrl } = require('../../utils/image.js');

Page({
  data: {
    nickname: '',
    signature: '',
    college: '',
    major: '',
    grade: '',
    building: '',
    campuses: [],
    campusIndex: -1,
    /** 显示用（可能是绝对地址，也可能是相对路径） */
    avatarUrl: '',
    /** 入库用：上传后拿到的相对路径 */
    avatarPath: '',
    uploading: false,
    saving: false,
    loading: true,
  },

  onLoad() {
    // 校区列表：发帖的「同校」是按 campus_id 匹配的，所以这里必须能让用户选
    api
      .campuses()
      .then((list) => this.setData({ campuses: list || [] }))
      .catch(() => {});
    api
      .myProfile()
      .then((user) => {
        this.setData({
          nickname: user.nickname || '',
          signature: user.signature || '',
          college: user.college || '',
          major: user.major || '',
          grade: user.grade || '',
          building: user.building || '',
          // 库里存的是相对路径，这里必须拼成完整地址，否则页面上是灰的
          avatarUrl: fullUrl(user.avatarUrl),
          loading: false,
        });
        const list = this.data.campuses;
        if (user.campusId && list.length) {
          const idx = list.findIndex((x) => x.id === user.campusId);
          if (idx >= 0) {
            this.setData({ campusIndex: idx });
          }
        }
      })
      .catch(() => this.setData({ loading: false }));
  },

  /** 选择校区 */
  onCampusChange(e) {
    this.setData({ campusIndex: Number(e.detail.value) });
  },

  onInput(e) {
    const field = e.currentTarget.dataset.field;
    this.setData({ [field]: e.detail.value });
  },

  /** 选图 + 上传头像（走和商品图同一条上传通道） */
  chooseAvatar() {
    if (this.data.uploading) {
      return;
    }
    upload
      .pickImages(1)
      .then((files) => {
        if (!files.length) {
          return null;
        }
        this.setData({ uploading: true });
        return upload.uploadOne(files[0].path).then((data) => {
          this.setData({
            // 库里存相对路径，显示拼完整地址（换 IP 不受影响）
            avatarPath: data.path || data.url,
            avatarUrl: data.url || data.path,
          });
        });
      })
      .catch(() => {})
      .then(() => this.setData({ uploading: false }));
  },

  save() {
    if (this.data.saving) {
      return;
    }
    if (!this.data.nickname.trim() || this.data.nickname.trim().length < 2) {
      wx.showToast({ title: '昵称至少 2 个字', icon: 'none' });
      return;
    }
    const payload = {
      nickname: this.data.nickname.trim(),
      signature: this.data.signature.trim() || undefined,
      college: this.data.college.trim() || undefined,
      major: this.data.major.trim() || undefined,
      grade: this.data.grade.trim() || undefined,
      building: this.data.building.trim() || undefined,
    };
    // 只有换过头像才提交 avatarUrl，避免把旧的绝对地址又写回去
    const camp = this.data.campuses[this.data.campusIndex];
    if (camp) {
      payload.campusId = camp.id;
    }
    if (this.data.avatarPath) {
      payload.avatarUrl = this.data.avatarPath;
    }

    this.setData({ saving: true });
    api
      .updateProfile(payload)
      .then((user) => {
        const app = getApp();
        app.globalData.user = app.globalData.user
          ? Object.assign({}, app.globalData.user, user)
          : user;
        wx.showToast({ title: '已保存', icon: 'success' });
        setTimeout(() => wx.navigateBack(), 600);
      })
      .catch(() => {})
      .then(() => this.setData({ saving: false }));
  },
});
