#!/usr/bin/env node
/**
 * 校园集市 · 举报与治理链路测试（M10）
 *
 * 覆盖：
 *   举报提交（重复拦、不能举报自己、类型校验） → 权限（普通用户进不了后台）
 *   → 后台队列 → 下架处置（内容真的消失） → 处置结果反馈举报人
 *   → 用户管理（搜索、禁言、解除） → 敏感词库（新增后立即生效、删除后失效）
 *   → 数据看板 → 操作审计日志
 *
 * 用法：node tools/test-admin-report.mjs [baseUrl]
 * 前置：服务端已启动；13800001111(A) / 13800002222(B) 已认证，密码 CAMPUS_TEST_PASSWORD；
 *       管理员 18800000000 / CAMPUS_ADMIN_PASSWORD。
 */

const BASE = process.argv[2] || 'http://127.0.0.1:8090';
const PASSWORD = (process.env.CAMPUS_TEST_PASSWORD || '');
const ADMIN = { account: '18800000000', password: (process.env.CAMPUS_ADMIN_PASSWORD || '') };
const ACC = {
  A: { phone: '13800001111' },
  B: { phone: '13800002222' },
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
    body: { account: cred.account || cred.phone, password: cred.password || PASSWORD },
  });
  if (r.code !== 0) {
    throw new Error(`${cred.account || cred.phone} 登录失败：${r.message}`);
  }
  return { token: r.data.token, userId: r.data.user.id, nickname: r.data.user.nickname };
}

async function ensureFriend(x, y) {
  const rel = await api('GET', `/api/v1/friends/${y.userId}/relation`, { token: x.token });
  if (rel.data?.status === 'friend') {
    return;
  }
  const inbox = await api('GET', '/api/v1/friends/requests?box=in&status=0&size=50', { token: y.token });
  for (const r of inbox.data?.records ?? []) {
    if (r.fromUser && r.fromUser.id === x.userId) {
      await api('POST', `/api/v1/friends/requests/${r.id}/reject`, { token: y.token });
    }
  }
  const sent = await api('POST', '/api/v1/friends/requests', {
    token: x.token, body: { toUserId: y.userId, message: '治理测试加个好友' },
  });
  if (sent.code === 0) {
    await api('POST', `/api/v1/friends/requests/${sent.data.id}/accept`, { token: y.token });
  }
}

async function main() {
  console.log(`校园集市 · M10 举报与治理测试\n目标：${BASE}\n`);

  section('0. 登录');
  const admin = await login(ADMIN);
  const A = await login(ACC.A);
  const B = await login(ACC.B);
  await ensureFriend(A, B);
  console.log(`  admin #${admin.userId} / A #${A.userId} / B #${B.userId}`);

  section('1. 造一条可举报的内容');
  const post = await api('POST', '/api/v1/posts', {
    token: A.token,
    body: { categoryId: 1, title: '二手交易帖', content: '这是一条用于测试举报流程的动态' },
  });
  ok('A 发布动态成功', post.code === 0 && post.data.id, post);
  const postId = post.data.id;

  section('2. 提交举报');
  const report = await api('POST', '/api/v1/reports', {
    token: B.token,
    body: { targetType: 1, targetId: postId, reasonCode: 1, reasonText: '疑似广告' },
  });
  ok('B 举报动态成功', report.code === 0 && report.data > 0, report);
  const reportId = report.data;

  const duplicate = await api('POST', '/api/v1/reports', {
    token: B.token,
    body: { targetType: 1, targetId: postId, reasonCode: 1 },
  });
  ok('重复举报被拦(60001)', duplicate.code === 60001, duplicate);

  const self = await api('POST', '/api/v1/reports', {
    token: A.token,
    body: { targetType: 1, targetId: postId, reasonCode: 5 },
  });
  ok('不能举报自己的内容', self.code === 10001, self);

  const badType = await api('POST', '/api/v1/reports', {
    token: B.token, body: { targetType: 9, targetId: 1, reasonCode: 1 },
  });
  ok('非法举报类型被拒', badType.code === 10001, badType);

  const mine = await api('GET', '/api/v1/reports/mine', { token: B.token });
  ok('举报人能看到自己的举报', mine.code === 0 && mine.data.total >= 1, mine.data && mine.data.total);

  section('3. 后台权限');
  const notAdmin = await api('GET', '/api/v1/admin/reports', { token: B.token });
  ok('普通用户访问后台被拒(403)', notAdmin.http === 403 || notAdmin.code === 10003,
    { http: notAdmin.http, code: notAdmin.code });

  section('4. 举报队列与下架处置');
  const queue = await api('GET', '/api/v1/admin/reports?status=0&size=50', { token: admin.token });
  const row = queue.data.records.find((r) => r.id === reportId);
  ok('管理员看到待处理举报', Boolean(row), queue.data.records.length);
  ok('举报带目标摘要', row && row.targetSummary && row.targetSummary.length > 0, row && row.targetSummary);
  ok('举报带理由文案', row && row.reasonText === '疑似广告', row && row.reasonText);
  ok('举报带类型文案', row && row.targetTypeText === '动态', row && row.targetTypeText);

  const feedBefore = await api('GET', '/api/v1/posts/feed?size=50');
  ok('下架前动态在信息流里', feedBefore.data.records.some((p) => p.id === postId));

  const offline = await api('POST', `/api/v1/admin/reports/${reportId}/handle`, {
    token: admin.token, body: { action: 'OFFLINE', note: '广告内容，予以下架' },
  });
  ok('管理员处置：下架动态', offline.code === 0, offline);

  const feedAfter = await api('GET', '/api/v1/posts/feed?size=50');
  ok('下架后动态从信息流消失', !feedAfter.data.records.some((p) => p.id === postId));

  const handled = await api('GET', `/api/v1/admin/reports?status=1&size=50`, { token: admin.token });
  const handledRow = handled.data.records.find((r) => r.id === reportId);
  ok('举报状态变为已处理(1)', handledRow && handledRow.status === 1, handledRow && handledRow.status);
  ok('记录了处置动作', handledRow && handledRow.handleAction === '下架动态', handledRow && handledRow.handleAction);

  const again = await api('POST', `/api/v1/admin/reports/${reportId}/handle`, {
    token: admin.token, body: { action: 'IGNORE' },
  });
  ok('同一举报不能重复处置', again.code === 10001, again);

  const noti = await api('GET', '/api/v1/notifications?size=50', { token: B.token });
  ok('处置结果反馈给举报人',
    noti.data.records.some((n) => n.title.includes('举报已处理')),
    noti.data.records.slice(0, 3).map((n) => n.title));

  section('5. 用户管理');
  const users = await api('GET', `/api/v1/admin/users?keyword=${encodeURIComponent(A.nickname)}`,
    { token: admin.token });
  ok('按昵称搜到用户', users.code === 0 && users.data.records.some((u) => u.id === A.userId),
    users.data && users.data.records.length);
  const target = users.data.records.find((u) => u.id === A.userId);
  ok('手机号已脱敏', target && target.phoneMasked && target.phoneMasked.includes('*'),
    target && target.phoneMasked);
  ok('用户状态文案正常', target && target.statusText === '正常', target && target.statusText);

  const mute = await api('POST', `/api/v1/admin/users/${A.userId}/sanction`, {
    token: admin.token, body: { action: 'MUTE', days: 3, reason: '发布广告内容' },
  });
  ok('禁言 A', mute.code === 0, mute);

  const mutedUsers = await api('GET', `/api/v1/admin/users?keyword=${encodeURIComponent(A.nickname)}`,
    { token: admin.token });
  const mutedTarget = mutedUsers.data.records.find((u) => u.id === A.userId);
  ok('A 状态变为禁言', mutedTarget && mutedTarget.status === 1, mutedTarget && mutedTarget.status);
  ok('A 有解禁时间', Boolean(mutedTarget && mutedTarget.banUntil), mutedTarget && mutedTarget.banUntil);

  const mutedSend = await api('POST', '/api/v1/messages', {
    token: A.token, body: { toUserId: B.userId, content: '禁言期间还想私信' },
  });
  ok('禁言后不能发私信(20006)', mutedSend.code === 20006, mutedSend);

  const unban = await api('POST', `/api/v1/admin/users/${A.userId}/sanction`, {
    token: admin.token, body: { action: 'UNBAN', reason: '申诉通过' },
  });
  ok('解除处罚', unban.code === 0, unban);
  const unbanned = await api('GET', `/api/v1/admin/users?keyword=${encodeURIComponent(A.nickname)}`,
    { token: admin.token });
  const unbanTarget = unbanned.data.records.find((u) => u.id === A.userId);
  ok('A 恢复为正常', unbanTarget && unbanTarget.status === 0, unbanTarget && unbanTarget.status);

  const sendOk = await api('POST', '/api/v1/messages', {
    token: A.token, body: { toUserId: B.userId, content: '解禁后可以正常发消息了' },
  });
  ok('解禁后能发私信', sendOk.code === 0, sendOk);

  section('6. 敏感词库维护（改完立即生效）');
  const words = await api('GET', '/api/v1/admin/words?size=50', { token: admin.token });
  ok('能读到词库', words.code === 0 && words.data.total >= 15, words.data && words.data.total);
  ok('词条带等级文案',
    words.data.records.every((w) => ['提醒', '复审', '拦截'].includes(w.levelText)));

  const testWord = '测试违禁词' + String(Date.now()).slice(-4);
  const created = await api('POST', '/api/v1/admin/words', {
    token: admin.token, body: { word: testWord, level: 3, category: '测试' },
  });
  ok('新增拦截级词条', created.code === 0 && created.data > 0, created);

  const blockedPost = await api('POST', '/api/v1/posts', {
    token: A.token,
    body: { categoryId: 1, content: '这条动态包含' + testWord + '应该被拦下' },
  });
  ok('新词条立即生效（无需重启）', blockedPost.code === 30003, blockedPost);

  const del = await api('DELETE', `/api/v1/admin/words/${created.data}`, { token: admin.token });
  ok('删除词条', del.code === 0, del);

  const passPost = await api('POST', '/api/v1/posts', {
    token: A.token,
    body: { categoryId: 1, content: '这条动态包含' + testWord + '现在应该能发了' },
  });
  ok('删除后不再拦截', passPost.code === 0, passPost);

  section('7. 数据看板与审计');
  const dash = await api('GET', '/api/v1/admin/dashboard', { token: admin.token });
  ok('看板可用', dash.code === 0, dash);
  ok('用户数 > 0', dash.data.userCount > 0, dash.data.userCount);
  ok('成交率在 0-100 之间', dash.data.dealRate >= 0 && dash.data.dealRate <= 100, dash.data.dealRate);
  ok('待处理举报数可查', typeof dash.data.pendingReports === 'number', dash.data.pendingReports);
  ok('敏感词数 ≥15', dash.data.sensitiveWordCount >= 15, dash.data.sensitiveWordCount);

  const logs = await api('GET', '/api/v1/admin/audit-logs?size=50', { token: admin.token });
  ok('审计日志可查', logs.code === 0 && logs.data.total > 0, logs.data && logs.data.total);
  ok('记录了举报处置', logs.data.records.some((l) => l.action === 'REPORT_HANDLE'));
  ok('记录了用户处罚', logs.data.records.some((l) => l.action === 'USER_SANCTION'));
  ok('记录了词库变更', logs.data.records.some((l) => l.action === 'WORD_CREATE'));

  const byAction = await api('GET', '/api/v1/admin/audit-logs?action=WORD_CREATE', { token: admin.token });
  ok('审计日志可按动作过滤',
    byAction.data.records.every((l) => l.action === 'WORD_CREATE'),
    byAction.data.records.map((l) => l.action));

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
