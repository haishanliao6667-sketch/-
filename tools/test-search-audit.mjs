#!/usr/bin/env node
/**
 * 校园集市 · 全站搜索 + 内容审核队列 测试（M7 第一部 / M10-02）
 *
 * 本项目取「先发后审」：复审级动态/商品照常发布，同时自动进入人工复核队列。
 * 脚本自己发布含复审词的内容，直接验证：
 *   自动入队 → 动态通过后仍在展示 → 商品驳回后违规下架 → 审计日志。
 *
 * 用法：node tools/test-search-audit.mjs [服务地址]
 */

const BASE = process.argv[2] && !process.argv[2].startsWith('--')
  ? process.argv[2]
  : 'http://127.0.0.1:8090';
const PASSWORD = (process.env.CAMPUS_TEST_PASSWORD || '');
const ACC = { A: { phone: '13800001111' }, B: { phone: '13800002222' } };
const ADMIN = { account: '18800000000', password: (process.env.CAMPUS_ADMIN_PASSWORD || '') };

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

async function main() {
  console.log(`校园集市 · 搜索与审核队列测试\n目标：${BASE}\n`);

  const A = await login(ACC.A);
  const admin = await login(ADMIN);

  /* ---------------- 搜索 ---------------- */
  section('1. 全站搜索（M7）');

  const kw = '高数检索测试' + String(Date.now()).slice(-4);
  const seededPost = await api('POST', '/api/v1/posts', {
    token: A.token,
    body: { categoryId: 1, title: kw + ' 的动态', content: '这是用于搜索测试的动态正文 ' + kw },
  });
  const seededItem = await api('POST', '/api/v1/items', {
    token: A.token,
    body: {
      categoryId: 1,
      title: kw + ' 的教材',
      description: '搜索测试商品 ' + kw,
      price: 12.5,
      conditionLevel: 9,
    },
  });
  ok('造了两条可搜内容', seededPost.code === 0 && seededItem.code === 0,
    { post: seededPost.code, item: seededItem.code });

  const all = await api('GET', '/api/v1/search?keyword=' + encodeURIComponent(kw));
  ok('游客可搜索', all.code === 0, all.message);
  ok('搜到动态', all.data.hits.some((h) => h.type === 'post' && h.id === seededPost.data.id),
    all.data.hits.map((h) => h.type + ':' + h.id));
  ok('搜到商品', all.data.hits.some((h) => h.type === 'item' && h.id === seededItem.data.id));
  ok('返回分类计数', all.data.postCount >= 1 && all.data.itemCount >= 1,
    { post: all.data.postCount, item: all.data.itemCount });
  ok('每条结果都有 typeText 与标题',
    all.data.hits.every((h) => h.typeText && h.title), all.data.hits.slice(0, 2));

  const onlyItem = await api('GET', '/api/v1/search?type=item&keyword=' + encodeURIComponent(kw));
  ok('type=item 只返回商品', onlyItem.data.hits.every((h) => h.type === 'item'),
    onlyItem.data.hits.map((h) => h.type));
  ok('type=item 时动态计数为 0', onlyItem.data.postCount === 0, onlyItem.data.postCount);

  const byNickname = await api('GET', '/api/v1/search?type=user&keyword=' + encodeURIComponent(A.nickname));
  ok('能按昵称搜到用户', byNickname.data.hits.some((h) => h.type === 'user' && h.id === A.userId),
    byNickname.data.hits.map((h) => h.type + ':' + h.id));

  const empty = await api('GET', '/api/v1/search?keyword=' + encodeURIComponent('  '));
  ok('空关键词返回空结果（不报错）', empty.code === 0 && empty.data.hits.length === 0, empty.data);

  const noHit = await api('GET', '/api/v1/search?keyword=' + encodeURIComponent('不可能存在的词xyzzy'));
  ok('无命中时返回 0 条', noHit.code === 0 && noHit.data.total === 0, noHit.data.total);

  /* ---------------- 审核队列 ---------------- */
  section('2. 内容审核队列（M10-02）');

  // 复审级词条：带「先付款」的内容会被标记 auditLevel=2，便于在队列里看到命中词
  const pendingPost = await api('POST', '/api/v1/posts', {
    token: A.token,
    body: { categoryId: 1, title: '待审动态 ' + kw, content: '这条带先付款字样，用于审核队列测试' },
  });
  const pendingItem = await api('POST', '/api/v1/items', {
    token: A.token,
    body: {
      categoryId: 1,
      title: '待审商品 ' + kw,
      description: '这条也带先付款字样，用于审核队列测试',
      price: 30,
    },
  });

  const queuedPostId = pendingPost.code === 0 ? pendingPost.data.id : null;
  const queuedItemId = pendingItem.code === 0 ? pendingItem.data.id : null;
  ok('造了两条带复审词的内容', Boolean(queuedPostId && queuedItemId),
    { post: queuedPostId, item: queuedItemId });
  ok('先发后审：复审级动态照常发布',
    pendingPost.code === 0 && pendingPost.data.auditLevel === 2 && pendingPost.data.status === 1,
    { code: pendingPost.code, level: pendingPost.data?.auditLevel, status: pendingPost.data?.status });
  ok('先发后审：复审级商品照常上架',
    pendingItem.code === 0 && pendingItem.data.status === 1,
    { code: pendingItem.code, status: pendingItem.data?.status });

  const nonAdmin = await api('GET', '/api/v1/admin/contents', { token: A.token });
  ok('普通用户看不了审核队列(403)', nonAdmin.http === 403 || nonAdmin.code === 10003,
    { http: nonAdmin.http, code: nonAdmin.code });

  const queue = await api('GET', '/api/v1/admin/contents?type=post&size=50', { token: admin.token });
  ok('管理员能打开待审队列', queue.code === 0 && Array.isArray(queue.data.records), queue.message);

  const postQueue = await api('GET', '/api/v1/admin/contents?type=post&size=50', { token: admin.token });
  const itemQueue = await api('GET', '/api/v1/admin/contents?type=item&size=50', { token: admin.token });
  const rowPost = postQueue.data.records.find((r) => r.id === queuedPostId);
  const rowItem = itemQueue.data.records.find((r) => r.id === queuedItemId);
  ok('复审级动态无需改库，自动进入待复核队列', Boolean(rowPost),
    postQueue.data.records.map((r) => r.id).slice(0, 8));
  ok('复审级商品无需改库，自动进入待复核队列', Boolean(rowItem),
    itemQueue.data.records.map((r) => r.id).slice(0, 8));

  if (rowPost) {
    ok('动态队列条目带命中词、等级和已发布状态',
      rowPost.auditLevel === 2 && rowPost.auditLevelText === '复审'
        && /先付款/.test(rowPost.auditHits || '') && /待复核/.test(rowPost.statusText || '')
        && rowPost.reviewStatus === 1,
      { level: rowPost.auditLevel, hits: rowPost.auditHits, status: rowPost.statusText });
    ok('动态队列条目带作者名', Boolean(rowPost.authorName), rowPost.authorName);

    const passPost = await api('POST', `/api/v1/admin/contents/post/${rowPost.id}/approve`,
      { token: admin.token });
    ok('已发布的复审级动态可以通过人工复核', passPost.code === 0, passPost);

    const after = await api('GET', '/api/v1/admin/contents?type=post&size=50', { token: admin.token });
    ok('通过后该动态离开待复核队列', !after.data.records.some((r) => r.id === rowPost.id));
    const visible = await api('GET', `/api/v1/posts/${rowPost.id}`, { token: A.token });
    ok('通过后动态仍正常展示', visible.code === 0 && visible.data.status === 1, visible.code);
  }
  if (rowItem) {
    ok('商品队列条目带命中词、等级和在售状态',
      rowItem.auditLevel === 2 && rowItem.auditLevelText === '复审'
        && /先付款/.test(rowItem.auditHits || '') && /待复核/.test(rowItem.statusText || '')
        && rowItem.reviewStatus === 1,
      { level: rowItem.auditLevel, hits: rowItem.auditHits, status: rowItem.statusText });

    const rejectItem = await api('POST', `/api/v1/admin/contents/item/${rowItem.id}/reject`,
      { token: admin.token, body: { remark: '描述含诱导转账表述' } });
    ok('已发布的复审级商品可以驳回', rejectItem.code === 0, rejectItem);

    const detail = await api('GET', `/api/v1/items/${rowItem.id}`);
    ok('驳回后商品转为违规下架(5)', detail.code === 40001 || detail.data.status === 5,
      detail.code === 40001 ? '已不可见(40001)' : detail.data.status);
    const afterItem = await api('GET', '/api/v1/admin/contents?type=item&size=50', { token: admin.token });
    ok('驳回后该商品离开待复核队列', !afterItem.data.records.some((r) => r.id === rowItem.id));

    const again = await api('POST', `/api/v1/admin/contents/item/${rowItem.id}/reject`,
      { token: admin.token, body: { remark: '重复驳回' } });
    ok('审核过的不允许重复处理', again.code === 10001, again);
  }

  const logs = await api('GET', '/api/v1/admin/audit-logs?size=50', { token: admin.token });
  ok('审核动作进了审计日志',
    logs.data.records.some((l) => l.action === 'CONTENT_APPROVE' || l.action === 'CONTENT_REJECT'),
    logs.data.records.map((l) => l.action).slice(0, 6));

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
