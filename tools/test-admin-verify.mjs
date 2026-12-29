#!/usr/bin/env node
/**
 * 校园集市 · 学号认证审核链路测试（M10 第一块）
 *
 * 覆盖：
 *   注册 → 提交认证（待审核） → 非管理员访问后台被拒(403) → 管理员看待审队列
 *   → 驳回缺原因被拒(10001) → 驳回成功（原因下发、仍不能发布）
 *   → 另一人提交 → 通过 → 立刻能发布商品 → 重复审核被拒(10001)
 *
 * 用法：node tools/test-admin-verify.mjs [baseUrl]
 * 前置：服务端已启动；管理员 18800000000 / CAMPUS_ADMIN_PASSWORD 可登录。
 * 脚本每次运行都用新手机号注册，可反复执行。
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

/** 每次运行生成不重复的手机号，保证脚本可重复执行 */
function makePhone(seq) {
  return '138' + String(Date.now()).slice(-7) + String(seq);
}

async function register(phone, nickname) {
  const codeRes = await api('POST', `/api/v1/auth/code?phone=${phone}`);
  if (codeRes.code !== 0) {
    throw new Error('取验证码失败：' + codeRes.message);
  }
  const reg = await api('POST', '/api/v1/auth/register', {
    body: { phone, code: codeRes.data, password: (process.env.CAMPUS_TEST_PASSWORD || ''), nickname },
  });
  if (reg.code !== 0) {
    throw new Error('注册失败：' + reg.message);
  }
  const login = await api('POST', '/api/v1/auth/login', {
    body: { account: phone, password: (process.env.CAMPUS_TEST_PASSWORD || '') },
  });
  if (login.code !== 0) {
    throw new Error('登录失败：' + login.message);
  }
  return { token: login.data.token, userId: login.data.user.id, phone };
}

async function submitVerify(token, studentNo, realName) {
  return api('POST', '/api/v1/users/verify', {
    token,
    body: {
      studentNo,
      realName,
      college: '计算机科学与技术学院',
      major: '软件工程',
      grade: '2024级',
    },
  });
}

async function main() {
  console.log(`校园集市 · 认证审核链路测试\n目标：${BASE}\n`);

  section('0. 准备两个未认证账号');
  const stamp = String(Date.now()).slice(-6) + String(Math.floor(Math.random() * 10));
  const studentNoA = '2024' + stamp;
  const studentNoB = '2025' + stamp;
  const userA = await register(makePhone(1), '待审甲' + stamp.slice(-3));
  const userB = await register(makePhone(2), '待审乙' + stamp.slice(-3));
  console.log(`  甲 #${userA.userId} / 乙 #${userB.userId}`);

  section('1. 提交认证 → 进入待审核');
  const subA = await submitVerify(userA.token, studentNoA, '张三');
  ok('甲提交认证成功', subA.code === 0, subA);
  const meA = await api('GET', '/api/v1/users/me', { token: userA.token });
  ok('甲状态变为待审核(1)', meA.data.verifyStatus === 1, meA.data.verifyStatus);
  ok('待审核期间不能发布商品(20008)',
    (await api('POST', '/api/v1/items', {
      token: userA.token,
      body: { categoryId: 1, title: '未认证发帖', description: '测', price: 1 },
    })).code === 20008);

  section('2. 后台权限');
  const noAuth = await api('GET', '/api/v1/admin/verifications');
  ok('未登录访问后台被拒(401)', noAuth.http === 401 || noAuth.code === 10002,
    { http: noAuth.http, code: noAuth.code });
  const notAdmin = await api('GET', '/api/v1/admin/verifications', { token: userA.token });
  ok('普通用户访问后台被拒(403)', notAdmin.http === 403 || notAdmin.code === 10003,
    { http: notAdmin.http, code: notAdmin.code });

  const admin = await api('POST', '/api/v1/auth/login', { body: ADMIN });
  ok('管理员登录成功', admin.code === 0, admin.message);
  const adminToken = admin.data.token;

  section('3. 待审队列');
  const pending = await api('GET', '/api/v1/admin/verifications?page=1&size=50', { token: adminToken });
  ok('管理员可看待审队列', pending.code === 0 && Array.isArray(pending.data.records), pending.message);
  ok('队列含甲的申请', pending.data.records.some((r) => r.userId === userA.userId),
    pending.data.records.map((r) => r.userId));
  const row = pending.data.records.find((r) => r.userId === userA.userId);
  ok('队列含学号与真实姓名（仅审核可见）',
    row && row.studentNo === studentNoA && row.realName === '张三', row);

  section('4. 驳回');
  const rejectNoReason = await api('POST', `/api/v1/admin/verifications/${userA.userId}/reject`, {
    token: adminToken, body: {},
  });
  ok('驳回缺原因被拒(10001)', rejectNoReason.code === 10001, rejectNoReason);

  const rejected = await api('POST', `/api/v1/admin/verifications/${userA.userId}/reject`, {
    token: adminToken, body: { remark: '学号与姓名不匹配，请上传学生证照片' },
  });
  ok('驳回成功', rejected.code === 0, rejected);
  const meAfterReject = await api('GET', '/api/v1/users/me', { token: userA.token });
  ok('甲状态变为已驳回(3)', meAfterReject.data.verifyStatus === 3, meAfterReject.data.verifyStatus);
  ok('驳回原因下发给申请人',
    meAfterReject.data.verifyRemark === '学号与姓名不匹配，请上传学生证照片',
    meAfterReject.data.verifyRemark);
  ok('驳回后仍不能发布商品(20007)',
    (await api('POST', '/api/v1/items', {
      token: userA.token,
      body: { categoryId: 1, title: '还是不能卖', description: '测', price: 1 },
    })).code === 20007);

  section('5. 通过');
  const subB = await submitVerify(userB.token, studentNoB, '李四');
  ok('乙提交认证成功', subB.code === 0, subB);
  const approved = await api('POST', `/api/v1/admin/verifications/${userB.userId}/approve`, {
    token: adminToken, body: { remark: '信息核对无误' },
  });
  ok('通过成功', approved.code === 0, approved);
  const meB = await api('GET', '/api/v1/users/me', { token: userB.token });
  ok('乙状态变为已认证(2)', meB.data.verifyStatus === 2, meB.data.verifyStatus);

  const publish = await api('POST', '/api/v1/items', {
    token: userB.token,
    body: { categoryId: 1, title: '认证通过后发的第一件闲置', description: '测试解锁', price: 9.9 },
  });
  ok('通过后立刻能发布商品（链路闭环）', publish.code === 0 && publish.data.id, publish);

  const approveAgain = await api('POST', `/api/v1/admin/verifications/${userB.userId}/approve`, {
    token: adminToken, body: {},
  });
  ok('重复审核被拒(10001)', approveAgain.code === 10001, approveAgain);

  const pendingAfter = await api('GET', '/api/v1/admin/verifications?page=1&size=50', { token: adminToken });
  ok('队列里已无这两人',
    !pendingAfter.data.records.some((r) => r.userId === userA.userId || r.userId === userB.userId));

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
