const api = require('../../utils/api.js');

Page({
  data: {
    verifyStatus: 0,
    verifyRemark: '',
    studentNo: '',
    realName: '',
    college: '',
    major: '',
    grade: '',
    submitting: false,
    loading: true,
  },

  onShow() {
    if (!getApp().requireLogin()) {
      this.setData({ loading: false });
      return;
    }
    api
      .myProfile()
      .then((user) => {
        this.setData({
          verifyStatus: user.verifyStatus || 0,
          verifyRemark: user.verifyRemark || '',
          college: user.college || '',
          major: user.major || '',
          grade: user.grade || '',
          loading: false,
        });
      })
      .catch(() => this.setData({ loading: false }));
  },

  onStudentNoInput(e) {
    this.setData({ studentNo: e.detail.value });
  },

  onRealNameInput(e) {
    this.setData({ realName: e.detail.value });
  },

  onCollegeInput(e) {
    this.setData({ college: e.detail.value });
  },

  onMajorInput(e) {
    this.setData({ major: e.detail.value });
  },

  onGradeInput(e) {
    this.setData({ grade: e.detail.value });
  },

  submit() {
    const { studentNo, realName, college, major, grade } = this.data;
    if (!/^\d{6,20}$/.test(studentNo.trim())) {
      wx.showToast({ title: '学号需 6-20 位数字', icon: 'none' });
      return;
    }
    if (realName.trim().length < 2) {
      wx.showToast({ title: '请填真实姓名', icon: 'none' });
      return;
    }
    if (!college.trim()) {
      wx.showToast({ title: '请填院系', icon: 'none' });
      return;
    }
    if (this.data.submitting) {
      return;
    }
    this.setData({ submitting: true });
    api
      .submitVerify({
        studentNo: studentNo.trim(),
        realName: realName.trim(),
        college: college.trim(),
        major: major.trim() || undefined,
        grade: grade.trim() || undefined,
      })
      .then(() => {
        wx.showToast({ title: '已提交，等待审核', icon: 'success' });
        this.setData({ verifyStatus: 1 });
      })
      .catch(() => {})
      .then(() => this.setData({ submitting: false }));
  },
});
