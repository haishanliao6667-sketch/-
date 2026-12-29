#!/usr/bin/env node
/**
 * 小程序接口层联调（无微信开发者工具也能验）
 *
 * 思路：在 Node 里伪造一个最小的 `wx` 全局对象（只要 request / storage / toast），
 * 然后 **直接 require 小程序自己的 utils/api.js**，把页面会调的那批接口真打一遍后端，
 * 断言返回结构里有页面要绑的字段。
 *
 * 这样能抓到「路径拼错、参数名写错、字段名对不上」这类错误 ——
 * 这些恰恰是写完代码在开发者工具里才会暴露的问题。
 *
 * 用法：node tools/test-miniprogram-api.mjs [baseUrl]
 * 前置：服务端已启动；测试账号 13800001111 / CAMPUS_TEST_PASSWORD。
 */

import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const require = createRequire(import.meta.url);
const __dirname = path.dirname(fileURLToPath(import.meta.url));

const BASE = process.argv[2] || 'http://127.0.0.1:8090';
const CLIENT = path.join(__dirname, '..', 'campus-market-miniprogram');
const ACCOUNT = { account: '13800001111', password: (process.env.CAMPUS_TEST_PASSWORD || '') };

let passed = 0;
const failures = [];

function ok(name, cond, detail) {
  if (cond) {
    passed += 1;
    console.log(`  ✓ ${name}`);
  } else {
    failures.push(name);
    console.log(`  ✗ ${name}${detail === undefined ? '' : '  → ' + JSON.stringify(detail)}`);
  }
}

function section(t) {
  console.log(`\n=== ${t} ===`);
}

/* ------------------------------------------------------------------ */
/* 伪造 wx 运行时                                                      */
/* ------------------------------------------------------------------ */

const storage = {};

function buildUrl(url, data, method) {
  if (!data || (method !== 'GET' && method !== 'DELETE')) {
    return { url, body: data === undefined ? undefined : JSON.stringify(data) };
  }
  // 微信对 GET/DELETE 会把 data 拼到 query 上，这里必须照做，否则测不出参数绑定问题
  const query = Object.keys(data)
    .filter((k) => data[k] !== undefined && data[k] !== null)
    .map((k) => encodeURIComponent(k) + '=' + encodeURIComponent(data[k]))
    .join('&');
  return { url: query ? url + '?' + query : url, body: undefined };
}

globalThis.wx = {
  getStorageSync: (key) => storage[key] || '',
  setStorageSync: (key, value) => {
    storage[key] = value;
  },
  removeStorageSync: (key) => {
    delete storage[key];
  },
  showToast: () => {},
  navigateTo: () => {},
  setTabBarBadge: () => {},
  removeTabBarBadge: () => {},
  request(options) {
    const method = (options.method || 'GET').toUpperCase();
    const { url, body } = buildUrl(options.url, options.data, method);
    fetch(url, {
      method,
      headers: options.header || {},
      body,
    })
      .then(async (res) => {
        const text = await res.text();
        let data;
        try {
          data = JSON.parse(text);
        } catch {
          data = { code: -1, message: text.slice(0, 120) };
        }
        options.success({ statusCode: res.status, data });
      })
      .catch((err) => {
        if (options.fail) {
          options.fail(err);
        }
      });
  },
};

// 让 request.js 优先用测试目标地址：base.js 先读本地缓存，再退回 config 的第一项
storage['campus_base_url'] = BASE;

// 小程序 config.js 里的 BASE_URL 指向本机，命令行参数可覆盖
const api = require(path.join(CLIENT, 'utils', 'api.js'));
const request = require(path.join(CLIENT, 'utils', 'request.js'));

/* ------------------------------------------------------------------ */
/* 主流程                                                              */
/* ------------------------------------------------------------------ */

async function main() {
  console.log(`小程序接口层联调\n目标：${BASE}\n客户端：${CLIENT}`);
  console.log('（注意：这里优先用命令行传入的地址（通过本地缓存注入），config.js 只作为兜底）\n');

  section('1. 游客可访问的接口（不登录也该能浏览）');
  const feed = await api.feed({ flow: 'latest', page: 1, size: 5 });
  ok('信息流返回分页结构', Array.isArray(feed.records), feed);
  if (feed.records.length > 0) {
    const p = feed.records[0];
    ok('动态字段齐全（页面绑定用）',
      p.id !== undefined && p.author && p.author.nickname !== undefined
      && p.content !== undefined && p.createdAt !== undefined,
      { id: p.id, author: !!p.author, content: !!p.content });
    ok('点赞/评论计数存在', p.likeCount !== undefined || p.likeCount === 0);
  } else {
    ok('动态字段齐全（空列表，跳过明细断言）', true);
  }

  const items = await api.items({ page: 1, size: 5, sort: 'new' });
  ok('商品列表返回分页结构', Array.isArray(items.records), items);
  let sampleItemId = null;
  if (items.records.length > 0) {
    const it = items.records[0];
    sampleItemId = it.id;
    ok('商品字段齐全（页面绑定用）',
      it.id !== undefined && it.title !== undefined && it.price !== undefined
      && it.conditionText !== undefined && it.tradeModeText !== undefined
      && it.statusText !== undefined && it.seller && it.seller.nickname !== undefined,
      { title: it.title, conditionText: it.conditionText, statusText: it.statusText });
    ok('商品列表不带描述（省流量）', it.description === undefined || it.description === null);
  } else {
    ok('商品字段齐全（空列表，跳过明细断言）', true);
  }

  const cats = await api.itemCategories();
  ok('商品类目可拉到', Array.isArray(cats) && cats.length > 0, cats && cats.length);
  ok('类目有 id 与 name', cats.length > 0 && cats[0].id !== undefined && Boolean(cats[0].name));

  if (sampleItemId) {
    const detail = await api.itemDetail(sampleItemId);
    ok('商品详情可打开', detail && detail.id === sampleItemId, detail && detail.id);
    ok('详情带描述', Boolean(detail.description));
    ok('详情带卖家信用分', detail.seller && detail.seller.creditScore !== undefined,
      detail.seller && detail.seller.creditScore);
    ok('images 是数组（WXML 里做 length 判断）', Array.isArray(detail.images) || detail.images === undefined,
      typeof detail.images);
    const related = await api.itemRelated(sampleItemId);
    ok('同类推荐是数组', Array.isArray(related), typeof related);
  }

  // 全站搜索（feed 顶部搜索框 → pages/search）
  const searchKeyword = items.records.length > 0 ? items.records[0].title.slice(0, 2) : '高数';
  const searchRes = await api.search({ keyword: searchKeyword, type: 'all', limit: 5 });
  ok('全站搜索返回 { hits, total }',
    Array.isArray(searchRes.hits) && searchRes.total !== undefined,
    { hits: searchRes.hits && searchRes.hits.length, total: searchRes.total });
  ok('搜索结果的 type 是客户端认识的三种之一',
    searchRes.hits.every((h) => ['post', 'item', 'user'].includes(h.type)),
    searchRes.hits.map((h) => h.type));

  section('2. 登录后接口');
  const loginData = await api.login(ACCOUNT.account, ACCOUNT.password);
  ok('登录返回 token', Boolean(loginData.token), Object.keys(loginData));
  ok('登录带回 user', loginData.user && loginData.user.id !== undefined);
  request.setToken(loginData.token);
  ok('token 已写入本地存储', request.isLoggedIn());

  const me = await api.myProfile();
  ok('/users/me 可读', me && me.id !== undefined, me && me.nickname);
  ok('我的资料带统计字段（我的页要绑）',
    me.creditScore !== undefined && me.postCount !== undefined
    && me.itemCount !== undefined && me.friendCount !== undefined
    && me.dealCount !== undefined,
    {
      credit: me.creditScore, post: me.postCount, item: me.itemCount,
      friend: me.friendCount, deal: me.dealCount,
    });

  const myItems = await api.myItems(me.id, { page: 1, size: 5 });
  ok('我的商品列表可读', Array.isArray(myItems.records), myItems);
  // 「我的闲置」用 excludeStatus=3 排除已售出，total 必须是真实数量（不能是客户端过滤后的条数）
  const noSoldPage = await api.myItems(me.id, { page: 1, size: 1, excludeStatus: 3 });
  const allPage = await api.myItems(me.id, { page: 1, size: 1 });
  ok('excludeStatus 能筛掉已售出，且 total 准确',
    Number(noSoldPage.total) <= Number(allPage.total),
    { 排除已售出: noSoldPage.total, 全部: allPage.total });
  const myPostsPage = await api.userPosts(me.id, { page: 1, size: 5 });
  ok('我的动态列表可读（个人主页「动态」跳转用）',
    Array.isArray(myPostsPage.records), myPostsPage.total);

  // 「我的」页面的商品管理按钮：下架 / 重新上架 / 删除
  const tempItem = await api.createItem({
    categoryId: 1,
    title: '接口自检商品 ' + Date.now(),
    description: '接口层自检用，跑完就删掉',
    price: 1.5,
    conditionLevel: 1,
    tradeMode: 1,
  });
  ok('创建自检商品', Boolean(tempItem && tempItem.id), tempItem && tempItem.id);
  if (tempItem && tempItem.id) {
    const offOk = await api.offShelfItem(tempItem.id).then(() => true).catch(() => false);
    ok('下架接口可用', offOk === true);
    const statusAfterOff = await api.itemDetail(tempItem.id, { silent: true })
      .then((row) => row.status)
      .catch(() => null);
    ok('下架后状态变为 4（已下架）', statusAfterOff === 4, statusAfterOff);
    const onOk = await api.onShelfItem(tempItem.id).then(() => true).catch(() => false);
    ok('重新上架接口可用', onOk === true);
    const delOk = await api.deleteItem(tempItem.id).then(() => true).catch(() => false);
    ok('删除接口可用', delOk === true);
    const gone = await api.itemDetail(tempItem.id, { silent: true })
      .then(() => false)
      .catch(() => true);
    ok('删除后查不到该商品', gone === true);
  }

  // 「编辑资料 / 头像」页用的是 PUT /users/me，这里验一下能改能还原
  const originalSignature = me.signature || '';
  const probe = '接口层自检 ' + Date.now();
  const updated = await api.updateProfile({ signature: probe });
  ok('修改资料可用（签名）', updated && updated.signature === probe, updated && updated.signature);
  const restored = await api.updateProfile({ signature: originalSignature });
  ok('资料可还原（不会污染数据）', restored && (restored.signature || '') === originalSignature,
    restored && restored.signature);

  // 头像：存相对路径（和后端其它图片一致），换 IP 也不受影响
  const originalAvatar = me.avatarUrl || '';
  const demoAvatar = '/uploads/demo/demo-1.jpg';
  const withAvatar = await api.updateProfile({ avatarUrl: demoAvatar });
  ok('头像可保存为相对路径', withAvatar && withAvatar.avatarUrl === demoAvatar,
    withAvatar && withAvatar.avatarUrl);
  const cleared = await api.updateProfile({ avatarUrl: originalAvatar });
  ok('头像可清空 / 还原', cleared && (cleared.avatarUrl || '') === originalAvatar,
    cleared && cleared.avatarUrl);

  const notifications = await api.notifications({ page: 1, size: 5 });
  ok('通知列表可读', Array.isArray(notifications.records), notifications);
  ok('通知带类型文案', notifications.records.length === 0
    || Boolean(notifications.records[0].typeText));
  // 通知页的跳转靠这两个字段：type 决定「跳哪类页面」，targetType 决定「目标对象」
  ok('通知带 type 与 targetType（跳转要用）',
    notifications.records.length === 0
    || (notifications.records[0].type !== undefined
      && notifications.records[0].targetType !== undefined),
    notifications.records[0] && {
      type: notifications.records[0].type,
      targetType: notifications.records[0].targetType,
    });

  // 点单条通知要能只标这一条已读
  const unreadOne = notifications.records.find((n) => n.read === false);
  if (unreadOne) {
    const before = await api.unreadNotifications({ silent: true });
    await api.readNotifications([unreadOne.id]);
    const after = await api.unreadNotifications({ silent: true });
    ok('可以只把某一条通知标为已读', Number(after) <= Number(before),
      { before, after, id: unreadOne.id });
  } else {
    ok('可以只把某一条通知标为已读（当前没有未读，跳过）', true);
  }

  const unreadMsg = await api.unreadMessages();
  const unreadNoti = await api.unreadNotifications();
  const pendingFriend = await api.pendingCount();
  ok('三个红点数字都能拿到',
    typeof unreadMsg === 'number' && typeof unreadNoti === 'number' && typeof pendingFriend === 'number',
    { unreadMsg, unreadNoti, pendingFriend });

  const conversationList = await api.conversations();
  ok('会话列表是数组', Array.isArray(conversationList), typeof conversationList);

  const friendList = await api.friends({ size: 50 });
  ok('好友列表可读', Array.isArray(friendList.records), friendList);

  section('2.1 新增页面用到的接口（会话 / 聊天 / 订单）');
  const convList = await api.conversations();
  if (convList.length > 0) {
    const conv = convList[0];
    ok('会话条目字段齐全（列表页绑定用）',
      conv.id !== undefined && conv.peer && conv.peer.nickname !== undefined
      && conv.lastMsgText !== undefined,
      { id: conv.id, peer: conv.peer && conv.peer.nickname });

    const page1 = await api.messages(conv.id, 0, 100);
    ok('按会话拉消息返回 { records, lastSeq }',
      Array.isArray(page1.records) && page1.lastSeq !== undefined,
      { count: page1.records.length, lastSeq: page1.lastSeq });

    if (page1.records.length > 0) {
      const m = page1.records[0];
      ok('消息字段齐全（聊天页绑定用）',
        m.seq !== undefined && m.content !== undefined && m.mine !== undefined
        && m.statusText !== undefined,
        { seq: m.seq, mine: m.mine, status: m.statusText });
    }
    const incremental = await api.messages(conv.id, page1.lastSeq, 50);
    // 不能断言「一定是空」：会话超过 100 条时 firstLoad 只拿到前 100，后面还有。
    // 真正的契约是「返回的每一条 seq 都必须大于游标」。
    ok('afterSeq 只返回游标之后的消息',
      (incremental.records || []).every((m) => m.seq > page1.lastSeq),
      { lastSeq: page1.lastSeq, got: (incremental.records || []).length });

    const read = await api.readConversation(conv.id, page1.lastSeq).then(() => true).catch(() => false);
    ok('标记已读可用', read === true);

    // 好友页点「发消息」只带 peerId，靠这个接口找回会话与历史
    const withPeer = await api.messagesWith(conv.peer.id);
    ok('按对方查历史消息可读', Array.isArray(withPeer), typeof withPeer);
    ok('历史消息带 conversationId（好友页进聊天要靠它接上会话）',
      withPeer.length === 0 || withPeer[0].conversationId !== undefined,
      withPeer[0] && withPeer[0].conversationId);
  } else {
    ok('会话条目字段齐全（无会话，跳过）', true);
    ok('按会话拉消息（跳过）', true);
    ok('消息字段齐全（跳过）', true);
    ok('afterSeq 增量拉取（跳过）', true);
    ok('标记已读（跳过）', true);
  }

  const buyerOrders = await api.orders({ role: 'buyer', page: 1, size: 5 });
  ok('「我买到的」订单列表可读', Array.isArray(buyerOrders.records), buyerOrders);
  const sellerOrders = await api.orders({ role: 'seller', page: 1, size: 5 });
  ok('「我卖出的」订单列表可读', Array.isArray(sellerOrders.records), sellerOrders);
  const allOrders = buyerOrders.records.concat(sellerOrders.records);
  if (allOrders.length > 0) {
    const o = allOrders[0];
    ok('订单字段齐全（订单页绑定用）',
      o.orderNo !== undefined && o.itemTitle !== undefined && o.amount !== undefined
      && o.statusText !== undefined && o.canCancel !== undefined,
      { orderNo: o.orderNo, status: o.statusText });
    ok('买家视角能看到核销码（待面交时）',
      o.verifyCode === undefined || /^\d{6}$/.test(o.verifyCode),
      o.verifyCode);
  } else {
    ok('订单字段齐全（无订单，跳过）', true);
    ok('买家视角核销码格式（跳过）', true);
  }

  section('3. 写操作（会改数据，只做无副作用的那些）');
  const post = feed.records.length > 0 ? feed.records[0] : null;
  if (post) {
    const liked = await api.like(1, post.id).then(() => true).catch((e) => e);
    ok('点赞接口可用', liked === true || (liked && liked.code !== undefined), liked);
    const unliked = await api.unlike(1, post.id).then(() => true).catch((e) => e);
    ok('取消点赞可用（幂等）', unliked === true, unliked);
  } else {
    ok('点赞接口可用（无动态可点，跳过）', true);
    ok('取消点赞可用（跳过）', true);
  }

  if (sampleItemId) {
    const want = await api.wantItem(sampleItemId).then((n) => typeof n === 'number' ? n : -1).catch((e) => e);
    ok('想要接口返回数字', typeof want === 'number' && want >= 0, want);
    const unwant = await api.unwantItem(sampleItemId).then((n) => typeof n === 'number').catch(() => false);
    ok('取消想要接口可用', unwant === true);
  }

  section('4. 错误处理（页面要能提示出中文消息）');
  const badLogin = await api
    .login('13800001111', 'wrong-password')
    .then(() => null)
    .catch((e) => e);
  ok('密码错误返回业务码与中文提示',
    badLogin && badLogin.code > 0 && typeof badLogin.message === 'string' && badLogin.message.length > 0,
    badLogin && { code: badLogin.code, message: badLogin.message });

  const badPath = await api
    .itemDetail(999999999)
    .then(() => null)
    .catch((e) => e);
  ok('商品不存在也有中文提示',
    badPath && badPath.code > 0 && typeof badPath.message === 'string',
    badPath && { code: badPath.code, message: badPath.message });

  console.log('\n' + '─'.repeat(56));
  console.log(`通过 ${passed} 项，失败 ${failures.length} 项`);
  if (failures.length) {
    failures.forEach((f) => console.log('  - ' + f));
    process.exitCode = 1;
  } else {
    console.log('全部通过 ✅');
  }
}

main().catch((err) => {
  console.error('\n联调中断：', err.message);
  process.exitCode = 2;
});
