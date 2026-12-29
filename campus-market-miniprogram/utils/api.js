/**
 * 接口层：把后端 69 条接口按模块收口，页面只调这里，不直接拼路径。
 *
 * 与后端 controller 一一对应，改接口时只改这一个文件。
 */
const http = require('./request.js');

module.exports = {
  /* ---------------- 账号 ---------------- */
  sendCode: (phone) => http.post('/api/v1/auth/code?phone=' + phone),
  register: (payload) => http.post('/api/v1/auth/register', payload),
  login: (account, password) => http.post('/api/v1/auth/login', { account, password }),
  myProfile: (options) => http.get('/api/v1/users/me', undefined, options),
  updateProfile: (payload) => http.put('/api/v1/users/me', payload),
  submitVerify: (payload) => http.post('/api/v1/users/verify', payload),
  userProfile: (id, options) => http.get('/api/v1/users/' + id + '/profile', undefined, options),

  /* ---------------- 基础数据 ---------------- */
  campuses: () => http.get('/api/v1/campuses'),
  postCategories: () => http.get('/api/v1/categories/posts'),
  itemCategories: () => http.get('/api/v1/categories/items'),

  /* ---------------- 社区内容 ---------------- */
  feed: (params) => http.get('/api/v1/posts/feed', params),
  postDetail: (id) => http.get('/api/v1/posts/' + id),
  createPost: (payload) => http.post('/api/v1/posts', payload),
  deletePost: (id) => http.del('/api/v1/posts/' + id),
  like: (targetType, targetId) => http.post('/api/v1/likes', { targetType, targetId }),
  unlike: (targetType, targetId) => http.del('/api/v1/likes', { targetType, targetId }),
  collect: (targetType, targetId, folder) => http.post('/api/v1/collects', { targetType, targetId, folder }),
  uncollect: (targetType, targetId) => http.del('/api/v1/collects', { targetType, targetId }),
  comments: (postId, params) => http.get('/api/v1/posts/' + postId + '/comments', params),
  addComment: (postId, payload) => http.post('/api/v1/posts/' + postId + '/comments', payload),

  /* ---------------- 闲置交易 ---------------- */
  items: (params, options) => http.get('/api/v1/items', params, options),
  itemDetail: (id, options) => http.get('/api/v1/items/' + id, undefined, options),
  itemRelated: (id) => http.get('/api/v1/items/' + id + '/related'),
  wantItem: (id) => http.post('/api/v1/items/' + id + '/want'),
  unwantItem: (id) => http.del('/api/v1/items/' + id + '/want'),
  createItem: (payload) => http.post('/api/v1/items', payload),
  updateItem: (id, payload) => http.put('/api/v1/items/' + id, payload),
  offShelfItem: (id) => http.post('/api/v1/items/' + id + '/off-shelf'),
  onShelfItem: (id) => http.post('/api/v1/items/' + id + '/on-shelf'),
  deleteItem: (id) => http.del('/api/v1/items/' + id),
  myItems: (id, params) => http.get('/api/v1/users/' + id + '/items', params),
  userPosts: (id, params) => http.get('/api/v1/users/' + id + '/posts', params),

  /* ---------------- 订单 ---------------- */
  createOrder: (payload) => http.post('/api/v1/orders', payload),
  orders: (params) => http.get('/api/v1/orders', params),
  orderDetail: (id) => http.get('/api/v1/orders/' + id),
  confirmOrder: (id) => http.post('/api/v1/orders/' + id + '/confirm'),
  verifyOrder: (id, code) => http.post('/api/v1/orders/' + id + '/verify', { code }),
  cancelOrder: (id, reason) => http.post('/api/v1/orders/' + id + '/cancel', { reason }),
  createReview: (payload) => http.post('/api/v1/reviews', payload),
  userReviews: (id, params) => http.get('/api/v1/users/' + id + '/reviews', params),

  /* ---------------- 好友 ---------------- */
  friendRequest: (toUserId, message) => http.post('/api/v1/friends/requests', { toUserId, message }),
  friendRequests: (box, status) => http.get('/api/v1/friends/requests', { box, status }),
  pendingCount: () => http.get('/api/v1/friends/requests/pending-count'),
  acceptFriend: (id) => http.post('/api/v1/friends/requests/' + id + '/accept'),
  rejectFriend: (id) => http.post('/api/v1/friends/requests/' + id + '/reject'),
  friends: (params) => http.get('/api/v1/friends', params),
  updateFriend: (friendId, payload) => http.put('/api/v1/friends/' + friendId, payload),
  removeFriend: (friendId) => http.del('/api/v1/friends/' + friendId),
  relation: (userId) => http.get('/api/v1/friends/' + userId + '/relation'),
  mutual: (userId) => http.get('/api/v1/friends/' + userId + '/mutual'),
  block: (userId) => http.post('/api/v1/blocks/' + userId),
  unblock: (userId) => http.del('/api/v1/blocks/' + userId),
  blockList: () => http.get('/api/v1/blocks'),

  /* ---------------- 私信 ---------------- */
  sendMessage: (payload) => http.post('/api/v1/messages', payload),
  conversations: () => http.get('/api/v1/conversations'),
  messages: (id, afterSeq, size) => http.get('/api/v1/conversations/' + id + '/messages', { afterSeq, size }),
  readConversation: (id, lastSeq) => http.post('/api/v1/conversations/' + id + '/read', { lastSeq }),
  deleteConversation: (id) => http.del('/api/v1/conversations/' + id),
  messagesWith: (userId) => http.get('/api/v1/messages/with/' + userId),
  unreadMessages: (options) => http.get('/api/v1/messages/unread-count', undefined, options),

  /* ---------------- 通知 ---------------- */
  notifications: (params) => http.get('/api/v1/notifications', params),
  unreadNotifications: (options) => http.get('/api/v1/notifications/unread-count', undefined, options),
  readNotifications: (ids) => http.post('/api/v1/notifications/read', ids || []),

  /* ---------------- 搜索 ---------------- */
  search: (params) => http.get('/api/v1/search', params),

  /* ---------------- 举报 ---------------- */
  report: (payload) => http.post('/api/v1/reports', payload),
  myReports: (params) => http.get('/api/v1/reports/mine', params),

  /* ---------------- 上传 ---------------- */
  // 上传本身走 wx.uploadFile，见 utils/upload.js；这里只查配额
  uploadQuota: () => http.get('/api/v1/uploads/quota'),
};
