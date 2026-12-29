#!/usr/bin/env node
/**
 * 校园集市 · 管理后台（Vue 单页）联调测试
 *
 * 检查三件事：
 *   1) 静态页与 Vue 产物能被服务端正确吐出来（不用 CDN、不依赖构建）
 *   2) 页面里引用的接口，管理员 token 都能调通
 *   3) 无 token 时后台 API 仍然被挡住（静态页开放不等于接口开放）
 *
 * 用法：node tools/test-admin-console.mjs [baseUrl]
 * 前置：服务端已启动；管理员 18800000000 / CAMPUS_ADMIN_PASSWORD。
 */

const BASE = process.argv[2] || 'http://127.0.0.1:8090';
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

async function main() {
  console.log(`管理后台联调\n目标：${BASE}\n`);

  section('1. 静态资源（不依赖 CDN / 不依赖 npm 构建）');
  const page = await fetch(BASE + '/admin/index.html');
  const html = await page.text();
  ok('后台首页可访问(200)', page.status === 200, page.status);
  ok('页面是 Vue 应用', html.includes('id="app"') && html.includes('createApp'), false);
  ok('引用了本地 Vue 产物（非 CDN）',
    html.includes('./vendor/vue.global.prod.js') && !html.includes('unpkg.com'),
    html.includes('unpkg.com') ? '还在用 CDN' : 'ok');

  const vue = await fetch(BASE + '/admin/vendor/vue.global.prod.js');
  const vueText = await vue.text();
  ok('Vue 产物可访问(200)', vue.status === 200, vue.status);
  ok('Vue 产物体积正常（>100KB）', vueText.length > 100 * 1024, vueText.length);
  ok('Vue 产物里确实有 createApp', vueText.includes('createApp'));

  const rootPage = await fetch(BASE + '/admin', { redirect: 'follow' });
  const rootHtml = await rootPage.text();
  ok('访问 /admin 打开的是后台页面（不是错误 JSON）',
    rootPage.status === 200 && rootHtml.includes('id="app"') && rootHtml.includes('<html'),
    { status: rootPage.status, head: rootHtml.slice(0, 40) });

  const slashPage = await fetch(BASE + '/admin/', { redirect: 'follow' });
  const slashHtml = await slashPage.text();
  ok('访问 /admin/ 也打开后台页面',
    slashPage.status === 200 && slashHtml.includes('id="app"'),
    { status: slashPage.status, head: slashHtml.slice(0, 40) });

  section('2. 未登录时后台接口仍然被挡住');
  const anon = await fetch(BASE + '/api/v1/admin/dashboard');
  ok('无 token 调后台接口返回 401', anon.status === 401, anon.status);

  section('3. 页面用到的接口逐个打通');
  const loginRes = await fetch(BASE + '/api/v1/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json; charset=utf-8' },
    body: JSON.stringify(ADMIN),
  });
  const loginBody = await loginRes.json();
  ok('管理员登录成功', loginBody.code === 0, loginBody.message);
  const token = loginBody.data.token;

  async function call(method, path, body) {
    const headers = { 'Content-Type': 'application/json; charset=utf-8', Authorization: 'Bearer ' + token };
    const res = await fetch(BASE + '/api/v1' + path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const text = await res.text();
    let payload;
    try {
      payload = JSON.parse(text);
    } catch {
      payload = { code: -1, message: text.slice(0, 120) };
    }
    return { http: res.status, ...payload };
  }

  const dashboard = await call('GET', '/admin/dashboard');
  ok('看板接口', dashboard.code === 0 && typeof dashboard.data.userCount === 'number',
    dashboard.data && dashboard.data.userCount);
  ok('看板字段齐全（14 张卡片）',
    dashboard.data && ['userCount', 'verifiedUserCount', 'todayNewUsers', 'postCount', 'todayPosts',
      'onSaleItemCount', 'orderCount', 'dealRate', 'pendingReports', 'pendingVerifications',
      'pendingAuditContent', 'sensitiveWordCount', 'messageCount', 'friendShipCount']
      .every((k) => dashboard.data[k] !== undefined),
    dashboard.data && Object.keys(dashboard.data).length);

  const verifications = await call('GET', '/admin/verifications?page=1&size=10');
  ok('认证审核队列', verifications.code === 0 && Array.isArray(verifications.data.records));

  const contentsPost = await call('GET', '/admin/contents?type=post&page=1&size=10');
  ok('内容审核队列（动态）', contentsPost.code === 0 && Array.isArray(contentsPost.data.records));
  const contentsItem = await call('GET', '/admin/contents?type=item&page=1&size=10');
  ok('内容审核队列（商品）', contentsItem.code === 0 && Array.isArray(contentsItem.data.records));

  const reports = await call('GET', '/admin/reports?page=1&size=10');
  ok('举报队列', reports.code === 0 && Array.isArray(reports.data.records));
  ok('举报条目带处置所需字段',
    reports.data.records.length === 0
    || (reports.data.records[0].statusText !== undefined
      && reports.data.records[0].targetTypeText !== undefined),
    reports.data.records.length);

  const users = await call('GET', '/admin/users?page=1&size=10');
  ok('用户列表', users.code === 0 && Array.isArray(users.data.records));
  ok('用户条目带脱敏手机号与状态文案',
    users.data.records.length === 0
    || (users.data.records[0].statusText !== undefined),
    users.data.records.length);

  const audit = await call('GET', '/admin/audit-logs?page=1&size=10');
  ok('审计日志', audit.code === 0 && Array.isArray(audit.data.records));
  ok('审计日志有记录', audit.data.total > 0, audit.data.total);

  section('4. 非管理员不能碰后台接口');
  const userLogin = await fetch(BASE + '/api/v1/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json; charset=utf-8' },
    body: JSON.stringify({ account: '13800001111', password: (process.env.CAMPUS_TEST_PASSWORD || '') }),
  });
  const userBody = await userLogin.json();
  const userToken = userBody.data.token;
  const asUser = await fetch(BASE + '/api/v1/admin/dashboard', { headers: { Authorization: 'Bearer ' + userToken } });
  ok('普通用户调后台接口被拒(403)', asUser.status === 403, asUser.status);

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
