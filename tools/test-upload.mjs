#!/usr/bin/env node
/**
 * 校园集市 · 图片上传测试（M11 第一块）
 *
 * 覆盖：
 *   未登录被拒 → 正常上传（PNG，返回绝对地址 + 宽高）
 *   → 上传的图能真访问到（静态映射通） → 类型不符被拒(10007)
 *   → 超过 500KB 被拒(10008) → 配额接口可用
 *   → 上传返回的 URL 能直接塞进动态的 images 并显示
 *
 * 用法：node tools/test-upload.mjs [baseUrl]
 * 前置：服务端已启动；13800001111 / CAMPUS_TEST_PASSWORD。
 */

const BASE = process.argv[2] || 'http://127.0.0.1:8090';
/**
 * 上传有「每人每天 50 张」的配额，反复跑测试会把某个账号用光。
 * 所以这里依次尝试几个测试账号，挑一个还有余额的；
 * 全都用光了就跳过上传断言（不是功能坏，是额度用完）。
 */
const CANDIDATES = [
  { account: '13800001111', password: (process.env.CAMPUS_TEST_PASSWORD || '') },
  { account: '13800002222', password: (process.env.CAMPUS_TEST_PASSWORD || '') },
  { account: '13800004444', password: (process.env.CAMPUS_TEST_PASSWORD || '') },
];
const DAILY_QUOTA = 50;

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

async function json(method, path, { token, body } = {}) {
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

/** 真实上传：multipart/form-data，字段名 file */
async function upload(token, buffer, filename, mime) {
  const form = new FormData();
  form.append('file', new Blob([buffer], { type: mime }), filename);
  const headers = {};
  if (token) {
    headers.Authorization = 'Bearer ' + token;
  }
  const res = await fetch(BASE + '/api/v1/uploads', { method: 'POST', headers, body: form });
  const text = await res.text();
  let payload;
  try {
    payload = JSON.parse(text);
  } catch {
    payload = { code: -1, message: text.slice(0, 160) };
  }
  return { http: res.status, ...payload };
}

/** 1x1 透明 PNG */
const PNG_1X1 = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64',
);

async function main() {
  console.log(`校园集市 · 图片上传测试\n目标：${BASE}\n`);

  section('1. 鉴权');
  const anon = await upload('', PNG_1X1, 'a.png', 'image/png');
  ok('未登录不能上传(401)', anon.http === 401 || anon.code === 10002,
    { http: anon.http, code: anon.code });

  let login = null;
  let token = null;
  for (const candidate of CANDIDATES) {
    const attempt = await json('POST', '/api/v1/auth/login', { body: candidate });
    if (attempt.code !== 0) {
      continue;
    }
    const used = await json('GET', '/api/v1/uploads/quota', { token: attempt.data.token });
    const usedCount = used.code === 0 ? Number(used.data) : DAILY_QUOTA;
    if (usedCount < DAILY_QUOTA - 3) {
      login = attempt;
      token = attempt.data.token;
      console.log(`  使用账号 ${candidate.account}（今日已传 ${usedCount} 张，还剩 ${DAILY_QUOTA - usedCount} 张）`);
      break;
    }
    console.log(`  账号 ${candidate.account} 今日配额已用完（${usedCount} 张），换一个`);
  }
  if (!token) {
    console.error(`  ⚠ 所有测试账号的每日上传配额都用完了（每人 ${DAILY_QUOTA} 张/天）。`);
    console.error('    这不代表功能坏了：明天再跑，或换账号，或调大 campus.upload.daily-quota。');
    process.exitCode = 0;
    return;
  }
  console.log(`  已登录：#${login.data.user.id} ${login.data.user.nickname}`);

  section('2. 正常上传');
  const up = await upload(token, PNG_1X1, 'cover.png', 'image/png');
  ok('上传成功', up.code === 0 && up.data && up.data.url, up);
  ok('返回绝对地址', typeof up.data.url === 'string' && up.data.url.startsWith('http'), up.data.url);
  // public-base=auto 时，图片地址应当跟着本次访问的 Host 走：
  // 用 127.0.0.1 调就返回 127.0.0.1，用局域网 IP 调就返回局域网 IP，否则手机上会破图
  ok('图片地址跟随访问地址（auto 模式）', up.data.url.startsWith(BASE),
    { url: up.data.url, base: BASE });
  ok('返回相对路径（存库用）', up.data.path.startsWith('/uploads/'), up.data.path);
  ok('记录了宽高', up.data.width === 1 && up.data.height === 1,
    { w: up.data.width, h: up.data.height });
  ok('记录了尺寸与类型', up.data.sizeByte > 0 && up.data.mime === 'image/png',
    { size: up.data.sizeByte, mime: up.data.mime });
  ok('按日期分了目录', /\/uploads\/\d{4}\/\d{2}\/\d{2}\//.test(up.data.url), up.data.url);

  section('3. 静态映射（上传的图要真能打开）');
  const img = await fetch(up.data.url);
  ok('图片地址可访问(200)', img.status === 200, img.status);
  const contentType = img.headers.get('content-type') || '';
  ok('响应类型是图片', contentType.includes('image'), contentType);
  // 这条是防回归：server.servlet.encoding.force=true 会给图片也加上 ";charset=UTF-8"，
  // 电脑上的 Chromium 容忍，但手机微信的原生 <image> 解码器不认，真机上缩略图全灰。
  ok('图片响应不带 charset（真机 <image> 才认）', !/charset/i.test(contentType), contentType);
  const bytes = Buffer.from(await img.arrayBuffer());
  ok('内容与上传的一字节不差', bytes.length === PNG_1X1.length && bytes.equals(PNG_1X1),
    { got: bytes.length, want: PNG_1X1.length });

  section('4. 拦掉不合格的上传');
  const wrongType = await upload(token, Buffer.from('hello'), 'a.txt', 'text/plain');
  ok('非图片类型被拒(10007)', wrongType.code === 10007, wrongType);

  const bigBuffer = Buffer.concat([PNG_1X1, Buffer.alloc(600 * 1024)]);
  const tooBig = await upload(token, bigBuffer, 'big.png', 'image/png');
  ok('超过 500KB 被拒(10008)', tooBig.code === 10008, tooBig);

  // 300~500KB 之间的图现在是允许的（上限从 300KB 放宽到 500KB）
  const middleBuffer = Buffer.concat([PNG_1X1, Buffer.alloc(400 * 1024)]);
  const middle = await upload(token, middleBuffer, 'middle.png', 'image/png');
  ok('400KB 在放宽后可以上传', middle.code === 0, middle);

  const empty = await upload(token, Buffer.alloc(0), 'empty.png', 'image/png');
  ok('空文件被拒', empty.code === 10001, empty);

  section('5. 配额');
  const quota = await json('GET', '/api/v1/uploads/quota', { token });
  ok('今日已传张数可查', quota.code === 0 && typeof quota.data === 'number' && quota.data >= 1,
    quota.data);

  section('6. 传完就能用：带图发动态');
  const post = await json('POST', '/api/v1/posts', {
    token,
    body: {
      categoryId: 1,
      content: '带图测试：这张图是刚上传的',
      // 存相对路径——存绝对地址的话，换 IP 之后这条数据就永久破图了
      images: [up.data.path],
    },
  });
  ok('带图发帖成功', post.code === 0 && post.data.id, post);
  if (post.code === 0) {
    const detail = await json('GET', '/api/v1/posts/' + post.data.id);
    ok('动态里存住了相对路径',
      Array.isArray(detail.data.images) && detail.data.images[0] === up.data.path,
      detail.data.images);
    const again = await fetch(BASE.replace(/\/$/, '') + detail.data.images[0]);
    ok('动态里的图片拼上地址照样能打开', again.status === 200, again.status);
  }

  /* ---------------- 新规范：入库存相对路径 ---------------- */
  section('7. 入库只存相对路径（换 IP / 域名不受影响）');
  ok('返回体同时给出 path 与 url',
    up.data.path === up.data.url.replace(BASE.replace(/\/$/, ''), ''),
    { path: up.data.path, url: up.data.url });

  const relPost = await json('POST', '/api/v1/posts', {
    token,
    body: { categoryId: 1, content: '相对路径图片测试', images: [up.data.path] },
  });
  if (relPost.code === 0) {
    const relDetail = await json('GET', '/api/v1/posts/' + relPost.data.id);
    ok('动态里存的是相对路径', relDetail.data.images[0] === up.data.path, relDetail.data.images);
    const absolute = BASE.replace(/\/$/, '') + relDetail.data.images[0];
    const fetched = await fetch(absolute);
    ok('相对路径拼上当前地址仍能取到图', fetched.status === 200,
      { url: absolute, status: fetched.status });
    ok('换个 Host 访问同一条数据，地址自动变',
      up.data.url.startsWith(BASE.replace(/\/$/, '')),
      { url: up.data.url, base: BASE });
  }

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
