#!/usr/bin/env node
/**
 * 校园集市 · 私信链路测试（M6）
 *
 * 覆盖：
 *   好友准入（非好友拦 50003） → 发消息（幂等键去重） → seq 单调
 *   → 会话列表与未读数 → 按 afterSeq 拉取（离线补齐） → 标记已读（三态闭环）
 *   → 敏感词拦截 → 商品卡片消息 → 删除会话后被新消息重新激活
 *   → 越权拉取被拒 → 通知读取与已读
 *
 * 用法：node tools/test-messages.mjs [baseUrl]
 * 前置：服务端已启动；13800001111(A) / 13800002222(B) / 13800004444(C) 已认证，密码 CAMPUS_TEST_PASSWORD。
 * 脚本会保证 A-B 是好友、A-C 不是好友，因此可反复执行；消息按运行时时间戳去重。
 */

const BASE = process.argv[2] || 'http://127.0.0.1:8090';
const PASSWORD = (process.env.CAMPUS_TEST_PASSWORD || '');
const ACC = {
  A: { phone: '13800001111' },
  B: { phone: '13800002222' },
  C: { phone: '13800004444' },
};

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

async function api(method, path, { token, body } = {}) {
  const headers = { 'Content-Type': 'application/json; charset=utf-8' };
  if (token) {
    headers.Authorization = 'Bearer ' + token;
  }
  const res = await fetch(BASE + path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let payload;
  try {
    payload = JSON.parse(text);
  } catch {
    payload = { code: -1, message: text.slice(0, 160) };
  }
  return { http: res.status, ...payload };
}

async function login(cred) {
  const r = await api('POST', '/api/v1/auth/login', {
    body: { account: cred.phone, password: PASSWORD },
  });
  if (r.code !== 0) {
    throw new Error(`${cred.phone} 登录失败：${r.message}`);
  }
  return { token: r.data.token, userId: r.data.user.id, nickname: r.data.user.nickname };
}

/** 保证 x 与 y 是好友 */
async function ensureFriend(x, y) {
  const rel = await api('GET', `/api/v1/friends/${y.userId}/relation`, { token: x.token });
  if (rel.data?.status === 'friend') {
    return;
  }
  // 先把历史遗留的待处理申请清掉，避免 50002
  const inbox = await api('GET', '/api/v1/friends/requests?box=in&status=0&size=50', { token: y.token });
  for (const r of inbox.data?.records ?? []) {
    if (r.fromUser && r.fromUser.id === x.userId) {
      await api('POST', `/api/v1/friends/requests/${r.id}/reject`, { token: y.token });
    }
  }
  const sent = await api('POST', '/api/v1/friends/requests', {
    token: x.token, body: { toUserId: y.userId, message: '私信测试加个好友' },
  });
  if (sent.code === 50001) {
    return;
  }
  if (sent.code !== 0) {
    throw new Error('加好友失败：' + sent.message);
  }
  await api('POST', `/api/v1/friends/requests/${sent.data.id}/accept`, { token: y.token });
}

/** 保证 x 与 y 不是好友 */
async function ensureNotFriend(x, y) {
  await api('DELETE', `/api/v1/friends/${y.userId}`, { token: x.token });
  await api('DELETE', `/api/v1/friends/${x.userId}`, { token: y.token });
  await api('DELETE', `/api/v1/blocks/${y.userId}`, { token: x.token });
  await api('DELETE', `/api/v1/blocks/${x.userId}`, { token: y.token });
}

async function send(token, toUserId, content, extra = {}) {
  return api('POST', '/api/v1/messages', {
    token,
    body: { toUserId, content, clientMsgId: extra.clientMsgId, contentType: extra.contentType },
  });
}

async function main() {
  console.log(`校园集市 · M6 私信测试\n目标：${BASE}\n`);

  section('0. 登录与前置关系');
  const A = await login(ACC.A);
  const B = await login(ACC.B);
  const C = await login(ACC.C);
  console.log(`  A #${A.userId} / B #${B.userId} / C #${C.userId}`);
  await ensureFriend(A, B);
  await ensureNotFriend(A, C);
  ok('A 与 B 是好友',
    (await api('GET', `/api/v1/friends/${B.userId}/relation`, { token: A.token })).data.status === 'friend');
  ok('A 与 C 不是好友',
    (await api('GET', `/api/v1/friends/${C.userId}/relation`, { token: A.token })).data.status === 'none');

  section('1. 好友准入（M6-01）');
  const toStranger = await send(A.token, C.userId, '同学你好，想问下那本书还在吗');
  ok('非好友且对方未开陌生人私信 → 50003', toStranger.code === 50003, toStranger);

  const toSelf = await api('POST', '/api/v1/messages', {
    token: A.token, body: { toUserId: A.userId, content: '自言自语' },
  });
  ok('不能给自己发私信', toSelf.code === 10001, toSelf);

  const empty = await send(A.token, B.userId, '   ');
  ok('空内容被拒', empty.code === 10001, empty);

  section('2. 发消息与幂等（M6-03）');
  const nonce = Date.now();
  const m1 = await send(A.token, B.userId, '在吗？那本高数还在', { clientMsgId: `${nonce}-1` });
  ok('A 发给 B 成功', m1.code === 0 && m1.data.id, m1);
  ok('初始状态为「已送达」', m1.data.status === 1 && m1.data.statusText === '已送达', m1.data.status);
  ok('返回 mine=true', m1.data.mine === true);
  ok('seq 为正整数', typeof m1.data.seq === 'number' && m1.data.seq > 0, m1.data.seq);

  const resend = await send(A.token, B.userId, '在吗？那本高数还在', { clientMsgId: `${nonce}-1` });
  ok('同 clientMsgId 重发返回同一条（幂等）',
    resend.code === 0 && resend.data.id === m1.data.id,
    { first: m1.data.id, again: resend.data && resend.data.id });

  const m2 = await send(A.token, B.userId, '可以约明天下午', { clientMsgId: `${nonce}-2` });
  ok('第二条成功', m2.code === 0, m2);
  ok('seq 严格递增（+1）', m2.data.seq === m1.data.seq + 1,
    { first: m1.data.seq, second: m2.data.seq });
  ok('两条属于同一会话', m2.data.conversationId === m1.data.conversationId);

  section('3. 会话列表与未读（M6-05）');
  const convs = await api('GET', '/api/v1/conversations', { token: B.token });
  const conv = convs.data.find((c) => c.id === m1.data.conversationId);
  ok('B 的会话列表含该会话', Boolean(conv), convs.data.length);
  ok('会话带对方信息', conv && conv.peer && conv.peer.id === A.userId, conv && conv.peer);
  ok('会话摘要为最后一条', conv && conv.lastMsgText === '可以约明天下午', conv && conv.lastMsgText);
  ok('B 的未读数 ≥2', conv && conv.unread >= 2, conv && conv.unread);

  const unreadA = await api('GET', '/api/v1/messages/unread-count', { token: B.token });
  ok('未读总数 ≥2', unreadA.code === 0 && unreadA.data >= 2, unreadA.data);

  section('4. 离线补齐（M6-04）');
  const full = await api('GET', `/api/v1/conversations/${m1.data.conversationId}/messages?size=100`,
    { token: B.token });
  ok('能拉到全部消息', full.code === 0 && full.data.records.length >= 2);
  const seqs = full.data.records.map((r) => r.seq);
  ok('消息按 seq 升序', seqs.every((s, i) => i === 0 || seqs[i - 1] <= s), seqs.slice(-4));
  ok('B 视角 mine=false', full.data.records.every((r) => r.mine === false));

  const incremental = await api(
    'GET', `/api/v1/conversations/${m1.data.conversationId}/messages?afterSeq=${m1.data.seq}&size=100`,
    { token: B.token });
  ok('afterSeq 只返回新消息', incremental.data.records.length >= 1
    && incremental.data.records.every((r) => r.seq > m1.data.seq),
    incremental.data.records.map((r) => r.seq));

  const withUser = await api('GET', `/api/v1/messages/with/${B.userId}`, { token: A.token });
  ok('按用户查历史消息', withUser.code === 0 && withUser.data.length >= 2);

  section('5. 已读三态闭环（M6-03）');
  const read = await api('POST', `/api/v1/conversations/${m1.data.conversationId}/read`, {
    token: B.token, body: { lastSeq: m2.data.seq },
  });
  ok('B 标记已读', read.code === 0, read);

  const convsAfter = await api('GET', '/api/v1/conversations', { token: B.token });
  const convAfter = convsAfter.data.find((c) => c.id === m1.data.conversationId);
  ok('该会话未读清零', convAfter && convAfter.unread === 0, convAfter && convAfter.unread);

  const bView = await api('GET', `/api/v1/conversations/${m1.data.conversationId}/messages?size=100`,
    { token: B.token });
  ok('B 侧消息变为「已读」',
    bView.data.records.filter((r) => r.seq <= m2.data.seq).every((r) => r.status === 2),
    bView.data.records.map((r) => [r.seq, r.status]));

  const aView = await api('GET', `/api/v1/conversations/${m1.data.conversationId}/messages?size=100`,
    { token: A.token });
  const aOwn = aView.data.records.filter((r) => r.fromUserId === A.userId && r.seq <= m2.data.seq);
  ok('已读状态回写给发送方（三态闭环）', aOwn.length > 0 && aOwn.every((r) => r.status === 2),
    aOwn.map((r) => [r.seq, r.status]));

  section('6. 内容审核（M6-10）与商品卡片（M6-02）');
  const banned = await send(A.token, B.userId, '代写课程论文，包过');
  ok('私信命中拦截级敏感词(30003)', banned.code === 30003, banned);

  const card = await api('POST', '/api/v1/messages', {
    token: A.token,
    body: {
      toUserId: B.userId,
      contentType: 3,
      content: JSON.stringify({ itemId: 1, title: '高等数学 第七版', price: 25.5 }),
      clientMsgId: `${nonce}-card`,
    },
  });
  ok('商品卡片消息发送成功', card.code === 0 && card.data.contentType === 3, card);

  const convsCard = await api('GET', '/api/v1/conversations', { token: B.token });
  const convCard = convsCard.data.find((c) => c.id === card.data.conversationId);
  ok('会话摘要显示为 [商品卡片]', convCard && convCard.lastMsgText === '[商品卡片]',
    convCard && convCard.lastMsgText);

  section('7. 删除会话与重新激活');
  const del = await api('DELETE', `/api/v1/conversations/${m1.data.conversationId}`, { token: B.token });
  ok('B 删除会话', del.code === 0, del);
  const convsDel = await api('GET', '/api/v1/conversations', { token: B.token });
  ok('删除后列表不再显示', !convsDel.data.some((c) => c.id === m1.data.conversationId));

  await send(A.token, B.userId, '新消息能重新激活会话', { clientMsgId: `${nonce}-reactivate` });
  const convsRe = await api('GET', '/api/v1/conversations', { token: B.token });
  ok('对方发新消息后会话重新出现', convsRe.data.some((c) => c.id === m1.data.conversationId));

  section('8. 越权与鉴权');
  const strangerRead = await api('GET', `/api/v1/conversations/${m1.data.conversationId}/messages`,
    { token: C.token });
  ok('非会话参与方拉取被拒(10003)', strangerRead.code === 10003, strangerRead);

  const anon = await api('GET', '/api/v1/conversations');
  ok('未登录看会话列表被拒(401)', anon.http === 401 || anon.code === 10002,
    { http: anon.http, code: anon.code });

  section('9. 站内通知（M6-06）');
  const noti = await api('GET', '/api/v1/notifications?size=20', { token: B.token });
  ok('能读到通知列表', noti.code === 0 && Array.isArray(noti.data.records), noti.message);
  ok('通知带中文类型文案',
    noti.data.records.length === 0 || Boolean(noti.data.records[0].typeText),
    noti.data.records[0] && noti.data.records[0].typeText);

  const notiUnread = await api('GET', '/api/v1/notifications/unread-count', { token: B.token });
  ok('未读通知数可查', notiUnread.code === 0 && notiUnread.data >= 0, notiUnread.data);

  const markAll = await api('POST', '/api/v1/notifications/read', { token: B.token, body: [] });
  ok('全部标记已读', markAll.code === 0, markAll);
  const notiUnread2 = await api('GET', '/api/v1/notifications/unread-count', { token: B.token });
  ok('已读后未读数为 0', notiUnread2.data === 0, notiUnread2.data);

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
  console.error('\n测试中断：', err.message);
  process.exitCode = 2;
});
