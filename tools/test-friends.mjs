#!/usr/bin/env node
/**
 * 校园集市 · 好友关系链路测试（M5）
 *
 * 覆盖：
 *   申请（含重复申请拦截） → 关系状态四态 → 收件箱与红点 → 同意
 *   → 好友列表按分组/备注 → 备注只影响自己那一行（双行对称存储）
 *   → 共同好友 → 拉黑（连带解除好友、屏蔽主页、拦截再申请） → 解除拉黑
 *   → 删除好友（双向） → 未登录拦截
 *
 * 用法：node tools/test-friends.mjs [baseUrl]
 * 前置：服务端已启动；13800001111 / 13800002222 / 13800004444 已认证，密码 CAMPUS_TEST_PASSWORD。
 * 脚本开头会清理这三人的好友/申请/拉黑关系，因此可反复执行。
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

/** 清理两人之间的好友/申请/拉黑痕迹，保证脚本可重复执行 */
async function cleanup(x, y) {
  await api('DELETE', `/api/v1/friends/${y.userId}`, { token: x.token });
  await api('DELETE', `/api/v1/friends/${x.userId}`, { token: y.token });
  for (const [from, to] of [[x, y], [y, x]]) {
    const inbox = await api('GET', '/api/v1/friends/requests?box=in&status=0&size=50', { token: to.token });
    for (const r of inbox.data?.records ?? []) {
      if (r.fromUser && r.fromUser.id === from.userId) {
        await api('POST', `/api/v1/friends/requests/${r.id}/reject`, { token: to.token });
      }
    }
  }
  await api('DELETE', `/api/v1/blocks/${y.userId}`, { token: x.token });
  await api('DELETE', `/api/v1/blocks/${x.userId}`, { token: y.token });
}

async function addFriend(from, to, message) {
  const sent = await api('POST', '/api/v1/friends/requests', {
    token: from.token,
    body: { toUserId: to.userId, message },
  });
  if (sent.code !== 0) {
    throw new Error('发送申请失败：' + sent.message);
  }
  const accepted = await api('POST', `/api/v1/friends/requests/${sent.data.id}/accept`, { token: to.token });
  if (accepted.code !== 0) {
    throw new Error('同意申请失败：' + accepted.message);
  }
  return sent.data;
}

async function main() {
  console.log(`校园集市 · M5 好友关系测试\n目标：${BASE}\n`);

  section('0. 登录与清理');
  const A = await login(ACC.A);
  const B = await login(ACC.B);
  const C = await login(ACC.C);
  console.log(`  A #${A.userId} / B #${B.userId} / C #${C.userId}`);
  await cleanup(A, B);
  await cleanup(A, C);
  await cleanup(B, C);
  ok('清理后 A 与 B 无关系',
    (await api('GET', `/api/v1/friends/${B.userId}/relation`, { token: A.token })).data.status === 'none');

  section('1. 发起申请（M5-01）');
  const rel0 = await api('GET', `/api/v1/friends/${B.userId}/relation`, { token: A.token });
  ok('初始关系为 none', rel0.data.status === 'none', rel0.data.status);

  const sent = await api('POST', '/api/v1/friends/requests', {
    token: A.token, body: { toUserId: B.userId, message: '想请教一下高数教材' },
  });
  ok('A 向 B 发起申请', sent.code === 0 && sent.data.id, sent);
  ok('申请带附言', sent.data.message === '想请教一下高数教材', sent.data.message);
  ok('申请方向为 out', sent.data.direction === 'out', sent.data.direction);

  const dup = await api('POST', '/api/v1/friends/requests', {
    token: A.token, body: { toUserId: B.userId },
  });
  ok('重复申请被拦(50002)', dup.code === 50002, dup);

  const selfAdd = await api('POST', '/api/v1/friends/requests', {
    token: A.token, body: { toUserId: A.userId },
  });
  ok('不能加自己(50005)', selfAdd.code === 50005, selfAdd);

  section('2. 关系状态与收件箱（M5-02）');
  const relSent = await api('GET', `/api/v1/friends/${B.userId}/relation`, { token: A.token });
  ok('A 视角：已发送申请', relSent.data.status === 'request_sent', relSent.data.status);
  const relRecv = await api('GET', `/api/v1/friends/${A.userId}/relation`, { token: B.token });
  ok('B 视角：收到申请', relRecv.data.status === 'request_received', relRecv.data.status);

  const inbox = await api('GET', '/api/v1/friends/requests?box=in', { token: B.token });
  const mine = inbox.data.records.find((r) => r.fromUser && r.fromUser.id === A.userId);
  ok('B 收件箱能看到 A 的申请', Boolean(mine), inbox.data.records.length);
  ok('收件箱方向为 in', mine && mine.direction === 'in');

  const outbox = await api('GET', '/api/v1/friends/requests?box=out', { token: A.token });
  ok('A 发件箱能看到该申请', outbox.data.records.some((r) => r.toUser && r.toUser.id === B.userId));

  const badge = await api('GET', '/api/v1/friends/requests/pending-count', { token: B.token });
  ok('待处理红点数 ≥1', badge.code === 0 && badge.data >= 1, badge.data);

  const accept = await api('POST', `/api/v1/friends/requests/${sent.data.id}/accept`, { token: B.token });
  ok('B 同意申请', accept.code === 0, accept);

  ok('成为好友（双向）',
    (await api('GET', `/api/v1/friends/${B.userId}/relation`, { token: A.token })).data.status === 'friend'
    && (await api('GET', `/api/v1/friends/${A.userId}/relation`, { token: B.token })).data.status === 'friend');

  const acceptAgain = await api('POST', `/api/v1/friends/requests/${sent.data.id}/accept`, { token: B.token });
  ok('重复处理同一申请被拦(50007)', acceptAgain.code === 50007, acceptAgain);

  section('3. 好友列表、备注与分组（M5-03 / M5-06）');
  const listA = await api('GET', '/api/v1/friends?size=50', { token: A.token });
  const friendB = listA.data.records.find((r) => r.userId === B.userId);
  ok('A 的好友列表含 B', Boolean(friendB), listA.data.records.length);
  ok('未设备注时 displayName 用昵称', friendB && friendB.displayName === B.nickname, friendB && friendB.displayName);
  ok('默认分组为「同学」', friendB && friendB.groupName === '同学', friendB && friendB.groupName);

  const rename = await api('PUT', `/api/v1/friends/${B.userId}`, {
    token: A.token, body: { remark: '书友小李', groupName: '同乡' },
  });
  ok('A 设置备注与分组', rename.code === 0, rename);

  const listA2 = await api('GET', '/api/v1/friends?size=50', { token: A.token });
  const friendB2 = listA2.data.records.find((r) => r.userId === B.userId);
  ok('备注生效为 displayName', friendB2 && friendB2.displayName === '书友小李', friendB2 && friendB2.displayName);
  ok('分组生效', friendB2 && friendB2.groupName === '同乡', friendB2 && friendB2.groupName);

  const listB = await api('GET', '/api/v1/friends?size=50', { token: B.token });
  const friendA = listB.data.records.find((r) => r.userId === A.userId);
  ok('B 那行的备注不受影响（双行独立）', friendA && !friendA.remark, friendA && friendA.remark);

  const byGroup = await api('GET', '/api/v1/friends?groupName=' + encodeURIComponent('同乡'), { token: A.token });
  ok('按分组筛选命中', byGroup.data.records.some((r) => r.userId === B.userId));

  const otherGroup = await api('GET', '/api/v1/friends?groupName=社团', { token: A.token });
  ok('按分组筛选排除生效', !otherGroup.data.records.some((r) => r.userId === B.userId));

  section('4. 共同好友');
  await addFriend(B, C, '社团认识的');
  await addFriend(A, C, '一起做课设');
  const relAC = await api('GET', `/api/v1/friends/${C.userId}/relation`, { token: A.token });
  ok('A 与 C 的共同好友数是 1（B）', relAC.data.mutualFriendCount === 1, relAC.data.mutualFriendCount);
  const mutual = await api('GET', `/api/v1/friends/${C.userId}/mutual`, { token: A.token });
  ok('共同好友名单含 B', mutual.code === 0 && mutual.data.some((u) => u.id === B.userId),
    mutual.data && mutual.data.map((u) => u.id));

  section('5. 黑名单（M5-07）');
  const blocked = await api('POST', `/api/v1/blocks/${C.userId}`, { token: A.token });
  ok('A 拉黑 C', blocked.code === 0, blocked);

  const relBlocked = await api('GET', `/api/v1/friends/${C.userId}/relation`, { token: A.token });
  ok('A 视角：已拉黑', relBlocked.data.status === 'blocked', relBlocked.data.status);
  const relBlockedMe = await api('GET', `/api/v1/friends/${A.userId}/relation`, { token: C.token });
  ok('C 视角：被拉黑', relBlockedMe.data.status === 'blocked_me', relBlockedMe.data.status);

  const listA3 = await api('GET', '/api/v1/friends?size=50', { token: A.token });
  ok('拉黑连带解除好友关系', !listA3.data.records.some((r) => r.userId === C.userId));

  const profileBlocked = await api('GET', `/api/v1/users/${A.userId}/profile`, { token: C.token });
  ok('被拉黑者看不到对方主页(50004)', profileBlocked.code === 50004, profileBlocked);

  const profileByBlocker = await api('GET', `/api/v1/users/${C.userId}/profile`, { token: A.token });
  ok('拉黑者仍能看对方主页，并带 blocked=true',
    profileByBlocker.code === 0 && profileByBlocker.data.blocked === true, profileByBlocker);

  const reapply = await api('POST', '/api/v1/friends/requests', {
    token: C.token, body: { toUserId: A.userId },
  });
  ok('被拉黑后不能申请好友(50008)', reapply.code === 50008, reapply);

  const blockList = await api('GET', '/api/v1/blocks', { token: A.token });
  ok('黑名单列表含 C', blockList.code === 0 && blockList.data.some((u) => u.userId === C.userId));

  const blockAgain = await api('POST', `/api/v1/blocks/${C.userId}`, { token: A.token });
  ok('重复拉黑幂等', blockAgain.code === 0, blockAgain);

  const unblock = await api('DELETE', `/api/v1/blocks/${C.userId}`, { token: A.token });
  ok('解除拉黑', unblock.code === 0, unblock);
  const relAfter = await api('GET', `/api/v1/friends/${C.userId}/relation`, { token: A.token });
  ok('解除后回到 none（不自动恢复好友）', relAfter.data.status === 'none', relAfter.data.status);
  const profileAfterUnblock = await api('GET', `/api/v1/users/${C.userId}/profile`, { token: A.token });
  ok('解除后主页的 blocked 标记归零',
    profileAfterUnblock.code === 0 && profileAfterUnblock.data.blocked === false, profileAfterUnblock);

  section('6. 删除好友（M5-06）');
  const remove = await api('DELETE', `/api/v1/friends/${B.userId}`, { token: A.token });
  ok('A 删除好友 B', remove.code === 0, remove);
  ok('双向删除（B 那边也没了）',
    (await api('GET', `/api/v1/friends/${A.userId}/relation`, { token: B.token })).data.status === 'none');

  const removeAgain = await api('DELETE', `/api/v1/friends/${B.userId}`, { token: A.token });
  ok('重复删除提示不是好友(50003)', removeAgain.code === 50003, removeAgain);

  section('7. 鉴权');
  const anon = await api('GET', '/api/v1/friends');
  ok('未登录不能看好友列表(401)', anon.http === 401 || anon.code === 10002,
    { http: anon.http, code: anon.code });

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
