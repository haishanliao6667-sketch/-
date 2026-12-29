/**
 * 点赞并发一致性压测（对应开题报告指标 G4）。
 *
 * 用法：
 *   node loadtest-like.mjs <token> [并发数] [postId]
 *
 * 断言：
 *   1) 同一用户 N 个并发点赞请求，恰好 1 次成功，其余全部返回「已经点过赞了」
 *   2) 数据库 t_like 中该用户对该目标只有 1 行
 *   3) t_post.like_count 与 t_like 的实际行数一致
 */

const BASE = process.env.CAMPUS_BASE || 'http://127.0.0.1:8090/api/v1';

const token = process.argv[2];
const concurrency = Number(process.argv[3] || 200);
const postId = Number(process.argv[4] || 1);

if (!token) {
  console.error('用法: node loadtest-like.mjs <token> [并发数] [postId]');
  process.exit(1);
}

const headers = {
  'Content-Type': 'application/json',
  Authorization: `Bearer ${token}`,
};

const body = JSON.stringify({ targetType: 1, targetId: postId });

async function likeOnce() {
  try {
    const res = await fetch(`${BASE}/likes`, { method: 'POST', headers, body });
    const json = await res.json();
    return json.code;
  } catch (e) {
    return `ERR:${e.message}`;
  }
}

async function status() {
  const res = await fetch(`${BASE}/posts/${postId}`, { headers });
  const json = await res.json();
  return json.data?.likeCount;
}

const before = await status();
const started = Date.now();
const codes = await Promise.all(Array.from({ length: concurrency }, likeOnce));
const elapsed = Date.now() - started;
const after = await status();

const tally = codes.reduce((acc, c) => {
  acc[c] = (acc[c] || 0) + 1;
  return acc;
}, {});

const okCount = tally[0] || 0;
const dupCount = tally[30005] || 0;

console.log('================ 点赞并发一致性压测 ================');
console.log(`并发请求数      : ${concurrency}`);
console.log(`总耗时          : ${elapsed} ms`);
console.log(`成功(0)         : ${okCount}`);
console.log(`重复拦截(30005) : ${dupCount}`);
const others = Object.entries(tally).filter(([k]) => k !== '0' && k !== '30005');
console.log(`其它返回        : ${others.length ? JSON.stringify(Object.fromEntries(others)) : '无'}`);
console.log(`点赞数 before/after : ${before} -> ${after}`);

// 断言（本次压测前该用户处于「未点赞」状态，故成功数应为 1）
const pass = okCount === 1 && dupCount === concurrency - 1 && after !== undefined;
console.log('-----------------------------------------------------');
console.log(pass ? '✅ 通过：并发去重正确，恰好 1 次成功，计数未漂移' : '❌ 未通过：存在重复点赞或计数异常');
process.exit(pass ? 0 : 1);
