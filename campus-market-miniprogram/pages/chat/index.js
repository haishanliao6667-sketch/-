const api = require('../../utils/api.js');
const { timeAgo } = require('../../utils/format.js');

/** 轮询间隔：课程项目没上 WebSocket，先用短轮询模拟即时性 */
const POLL_MS = 3000;

Page({
  data: {
    conversationId: null,
    peerId: null,
    peerName: '',
    messages: [],
    input: '',
    lastSeq: 0,
    scrollTo: '',
    sending: false,
    loading: true,
  },

  onLoad(options) {
    const conversationId = Number(options.id) || 0;
    this.setData({
      conversationId,
      peerId: Number(options.peerId) || null,
      peerName: decodeURIComponent(options.peerName || '对方'),
    });
    wx.setNavigationBarTitle({ title: this.data.peerName });
    if (conversationId) {
      this.loadAll();
    } else if (this.data.peerId) {
      // 从好友列表进来只带了 peerId：先按对方反查有没有历史会话，
      // 有就接上（显示上文），没有才是全新对话。
      this.resolveConversation();
    } else {
      this.setData({ loading: false });
    }
  },

  /** 按 peerId 找回已有会话（含历史消息） */
  resolveConversation() {
    api
      .messagesWith(this.data.peerId)
      .then((list) => {
        if (list && list.length > 0) {
          const rows = list.map((m) => this.decorate(m));
          this.setData({
            conversationId: list[0].conversationId,
            messages: rows,
            lastSeq: rows[rows.length - 1].seq,
            loading: false,
          });
          this.scrollToBottom();
          this.markRead();
          // 有了会话 id 才能开始轮询
          this.startPolling();
        } else {
          this.setData({ loading: false });
        }
      })
      .catch(() => this.setData({ loading: false }));
  },

  onShow() {
    this.startPolling();
  },

  onHide() {
    this.stopPolling();
  },

  onUnload() {
    this.stopPolling();
  },

  /** 首次加载：把整段会话拉下来（最多 100 条），然后清零未读 */
  loadAll() {
    this.setData({ loading: true });
    return api
      .messages(this.data.conversationId, 0, 100)
      .then((page) => {
        const rows = (page.records || []).map((m) => this.decorate(m));
        this.setData({
          messages: rows,
          lastSeq: rows.length ? rows[rows.length - 1].seq : 0,
          loading: false,
        });
        this.scrollToBottom();
        this.markRead();
      })
      .catch(() => this.setData({ loading: false }));
  },

  /**
   * 轮询拉新消息。
   * 只取 afterSeq 之后的部分，所以即使一分钟轮询二十次，取到的数据量也很小；
   * 这就是后端「seq 单调递增」设计的直接收益。
   */
  startPolling() {
    this.stopPolling();
    if (!this.data.conversationId) {
      return; // 会话还没建，轮询没有意义
    }
    this.timer = setInterval(() => {
      if (!this.data.conversationId || this.data.sending) {
        return;
      }
      // 上一次还没回来就跳过：网络差时不能让请求越堆越多
      if (this._polling) {
        return;
      }
      this._polling = true;
      api
        .messages(this.data.conversationId, this.data.lastSeq, 50)
        .then((page) => {
          const incoming = (page.records || []).filter(
            (m) => m.seq > this.data.lastSeq,
          );
          if (incoming.length === 0) {
            return;
          }
          const rows = incoming.map((m) => this.decorate(m));
          this.setData({
            messages: this.data.messages.concat(rows),
            lastSeq: rows[rows.length - 1].seq,
          });
          this.scrollToBottom();
          this.markRead();
        })
        .catch(() => {})
        .then(() => {
          this._polling = false;
        });
    }, POLL_MS);
  },

  stopPolling() {
    if (this.timer) {
      clearInterval(this.timer);
      this.timer = null;
    }
  },

  decorate(message) {
    return {
      ...message,
      timeText: timeAgo(message.createdAt),
      showTime: true,
    };
  },

  scrollToBottom() {
    const list = this.data.messages;
    if (list.length === 0) {
      return;
    }
    this.setData({ scrollTo: 'msg-' + list.length });
  },

  markRead() {
    if (!this.data.conversationId) {
      return;
    }
    const lastSeq = this.data.lastSeq || undefined;
    api
      .readConversation(this.data.conversationId, lastSeq)
      .then(() => {
        // 读完立刻刷红点，否则「我的」tab 上的数字要等下次进页面才更新
        const app = getApp();
        if (app && app.refreshBadge) {
          app.refreshBadge();
        }
      })
      .catch(() => {});
  },

  onInput(e) {
    this.setData({ input: e.detail.value });
  },

  send() {
    const content = this.data.input.trim();
    if (!content) {
      return;
    }
    if (!this.data.peerId) {
      wx.showToast({ title: '缺少对方信息，请从会话列表进入', icon: 'none' });
      return;
    }
    if (this.data.sending) {
      return;
    }
    this.setData({ sending: true });
    api
      .sendMessage({
        toUserId: this.data.peerId,
        content,
        contentType: 1,
        // 客户端消息ID：断网重发时后端靠它去重，不会出现两条一样的
        clientMsgId: 'c' + Date.now() + '-' + Math.floor(Math.random() * 1000),
      })
      .then((message) => {
        const rows = this.data.messages.concat(this.decorate(message));
        const patch = {
          messages: rows,
          input: '',
          lastSeq: message.seq > this.data.lastSeq ? message.seq : this.data.lastSeq,
        };
        // 首次从好友列表进来时，会话是这条消息刚建的，这里补上 id 并开始轮询
        if (!this.data.conversationId && message.conversationId) {
          patch.conversationId = message.conversationId;
        }
        this.setData(patch);
        this.scrollToBottom();
        this.markRead();
        this.startPolling();
        getApp().refreshBadge();
      })
      .catch(() => {})
      .then(() => this.data.sending !== undefined && this.setData({ sending: false }));
  },
});
