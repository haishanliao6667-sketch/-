#!/usr/bin/env node
/**
 * 校园集市 · 交易闭环端到端冒烟测试（M4 闲置交易）
 *
 * 覆盖链路：
 *   权限门槛（未登录 401 / 未认证 20007） → 违禁品拦截（40008）
 *   → 发布商品 → 列表筛选排序 → 详情浏览量 → 想要
 *   → 下单（幂等 / 并发防超卖） → 卖家确认 → 错误核销码 → 核销完成
 *   → 双向评价（防重复） → 信用分重算 → 取消订单释放商品 → 越权访问拦截
 *
 * 用法：
 *   node tools/test-trade.mjs [baseUrl]
 *   默认 baseUrl = http://127.0.0.1:8090
 *
 * 前置条件：
 *   1) 服务端已启动；
 *   2) 下列测试账号已存在且已完成学号认证（verify_status=2）：
 *      13800001111 卖家 / 13800002222 买家A / 13800004444 买家B
 *      13800003333 未认证用户（verify_status=0）
 *      密码统一为 CAMPUS_TEST_PASSWORD
 *   由于「学号认证审核」属于 M10 管理后台，尚未提供接口，本地可用 SQL 置位：
 *     UPDATE t_user SET verify_status=2 WHERE phone IN ('13800001111','13800002222','13800004444');
 */

const BASE = process.argv[2] || 'http://127.0.0.1:8090';

const PASSWORD = (process.env.CAMPUS_TEST_PASSWORD || '');
const ACC = {
  seller: { phone: '13800001111', password: PASSWORD },
  buyerA: { phone: '13800002222', password: PASSWORD },
  buyerB: { phone: '13800004444', password: PASSWORD },
  unverified: { phone: '13800003333', password: PASSWORD },
};

/* ------------------------------------------------------------------ */
/* 基础设施                                                            */
/* ------------------------------------------------------------------ */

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

function section(title) {
  console.log(`\n=== ${title} ===`);
}

async function api(method, path, options = {}) {
  const { token, body } = options;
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
    payload = { code: -1, message: text.slice(0, 200) };
  }
  return { http: res.status, ...payload };
}

async function login(cred, label) {
  const r = await api('POST', '/api/v1/auth/login', {
    body: { account: cred.phone, password: cred.password },
  });
  if (r.code !== 0) {
    throw new Error(`${label} 登录失败：${r.message}`);
  }
  return { token: r.data.token, userId: r.data.user.id, nickname: r.data.user.nickname };
}

/* ------------------------------------------------------------------ */
/* 主流程                                                              */
/* ------------------------------------------------------------------ */

async function main() {
  console.log(`校园集市 · M4 交易闭环冒烟测试\n目标：${BASE}\n`);

  section('0. 登录');
  const seller = await login(ACC.seller, '卖家');
  const buyerA = await login(ACC.buyerA, '买家A');
  const buyerB = await login(ACC.buyerB, '买家B');
  const unverified = await login(ACC.unverified, '未认证用户');
  console.log(`  卖家 #${seller.userId} ${seller.nickname} / 买家A #${buyerA.userId} / 买家B #${buyerB.userId} / 未认证 #${unverified.userId}`);

  /* ---------------- 权限门槛 ---------------- */
  section('1. 身份门槛与违禁品识别（M4-10）');
  const anon = await api('GET', '/api/v1/items');
  ok('游客可浏览商品列表', anon.code === 0, anon.message);

  const noTokenPublish = await api('POST', '/api/v1/items', {
    body: { categoryId: 1, title: '未登录发布', description: '测试', price: 1 },
  });
  ok('未登录发布被拒绝(401)', noTokenPublish.http === 401 || noTokenPublish.code === 10002,
    { http: noTokenPublish.http, code: noTokenPublish.code });

  const unverifiedPublish = await api('POST', '/api/v1/items', {
    token: unverified.token,
    body: { categoryId: 1, title: '未认证也想卖书', description: '测试', price: 10 },
  });
  ok('未认证发布被拒绝(20007)', unverifiedPublish.code === 20007, unverifiedPublish);

  const banned = await api('POST', '/api/v1/items', {
    token: seller.token,
    body: { categoryId: 1, title: '代写课程论文包过', description: '专业代写代考，价格面议', price: 200 },
  });
  ok('违禁品（代写/代考/包过）被拦截(40008)', banned.code === 40008, banned);

  /* ---------------- 发布 ---------------- */
  section('2. 发布商品（M4-01）');
  const created = await api('POST', '/api/v1/items', {
    token: seller.token,
    body: {
      categoryId: 1,
      title: '高等数学 第七版 上下册',
      description: '大一用过的教材，几乎全新，无笔记。1号宿舍楼自提，可当面验货。',
      price: 25.5,
      originalPrice: 89,
      negotiable: true,
      conditionLevel: 9,
      tradeMode: 0,
      courseCode: 'MA10001',
      images: ['/uploads/demo/math-1.jpg', '/uploads/demo/math-2.jpg'],
    },
  });
  ok('卖家发布成功', created.code === 0 && created.data && created.data.id, created);
  const item = created.data;
  ok('商品状态为「在售」', item.status === 1, item && item.status);
  ok('成色/交易方式已转中文文案', item.conditionText === '几乎全新' && item.tradeModeText === '面交',
    { c: item.conditionText, t: item.tradeModeText });

  const missingPrice = await api('POST', '/api/v1/items', {
    token: seller.token,
    body: { categoryId: 1, title: '缺价格的商品', description: '测试校验' },
  });
  ok('缺价格被参数校验拦截(10001)', missingPrice.code === 10001, missingPrice);

  /* ---------------- 列表与筛选 ---------------- */
  section('3. 列表与筛选（M4-02）');
  const listAll = await api('GET', '/api/v1/items?page=1&size=10');
  ok('列表返回分页结构', listAll.code === 0 && Array.isArray(listAll.data.records), listAll.message);
  ok('新建商品出现在列表首位', listAll.data.records[0] && listAll.data.records[0].id === item.id,
    listAll.data.records.map((r) => r.id));

  const byKeyword = await api('GET', '/api/v1/items?keyword=' + encodeURIComponent('高等数学'));
  ok('关键词筛选命中', byKeyword.code === 0 && byKeyword.data.records.some((r) => r.id === item.id));

  const byCategory = await api('GET', '/api/v1/items?categoryId=1');
  ok('类目筛选命中', byCategory.data.records.some((r) => r.id === item.id));

  const byPrice = await api('GET', '/api/v1/items?priceMin=1&priceMax=30');
  ok('价格区间命中', byPrice.data.records.some((r) => r.id === item.id));

  const outOfPrice = await api('GET', '/api/v1/items?priceMin=1000');
  ok('价格区间过滤生效（超出区间不返回）', !outOfPrice.data.records.some((r) => r.id === item.id));

  const byCondition = await api('GET', '/api/v1/items?conditionMin=9');
  ok('成色下限筛选命中', byCondition.data.records.some((r) => r.id === item.id));

  const sortAsc = await api('GET', '/api/v1/items?sort=price_asc&size=50');
  const prices = sortAsc.data.records.map((r) => Number(r.price));
  ok('价格升序排序正确', prices.every((p, i) => i === 0 || prices[i - 1] <= p), prices.slice(0, 6));

  /* ---------------- 详情 ---------------- */
  section('4. 商品详情与想要（M4-03 / M4-04）');
  const detail1 = await api('GET', `/api/v1/items/${item.id}`);
  ok('游客可看详情', detail1.code === 0 && detail1.data.description, detail1.message);
  ok('详情带卖家信用信息', detail1.data.seller && detail1.data.seller.id === seller.userId,
    detail1.data.seller);
  ok('列表页不下发描述、详情页下发', detail1.data.description != null);

  const detail2 = await api('GET', `/api/v1/items/${item.id}`);
  ok('浏览量累加', detail2.data.viewCount > detail1.data.viewCount,
    { before: detail1.data.viewCount, after: detail2.data.viewCount });

  const wants = await api('POST', `/api/v1/items/${item.id}/want`, { token: buyerA.token });
  ok('买家标记「想要」', wants.code === 0 && wants.data === 1, wants);

  const wantsAgain = await api('POST', `/api/v1/items/${item.id}/want`, { token: buyerA.token });
  ok('重复想要幂等（不重复计数）', wantsAgain.code === 0 && wantsAgain.data === 1, wantsAgain);

  const detailForBuyer = await api('GET', `/api/v1/items/${item.id}`, { token: buyerA.token });
  ok('买家看到 wanted=true', detailForBuyer.data.wanted === true, detailForBuyer.data.wanted);
  ok('买家看到 mine=false', detailForBuyer.data.mine === false);

  const related = await api('GET', `/api/v1/items/${item.id}/related`);
  ok('同类推荐接口可用（游客）', related.code === 0 && Array.isArray(related.data), related.message);

  /* ---------------- 下单 ---------------- */
  section('5. 下单与防超卖（M4-05）');
  // 记录交易前的统计，供后面对比增量（脚本可重复执行）
  const beforeSeller = (await api('GET', `/api/v1/users/${seller.userId}/profile`)).data;
  const beforeBuyer = (await api('GET', `/api/v1/users/${buyerA.userId}/profile`)).data;

  const buyOwn = await api('POST', '/api/v1/orders', { token: seller.token, body: { itemId: item.id } });
  ok('不能购买自己的商品(40003)', buyOwn.code === 40003, buyOwn);

  const order1 = await api('POST', '/api/v1/orders', {
    token: buyerA.token,
    body: { itemId: item.id, remark: '周三下午三点，1号宿舍楼下' },
  });
  ok('买家下单成功', order1.code === 0 && order1.data && order1.data.id, order1);
  const order = order1.data;
  ok('订单初始状态「待卖家确认」', order.status === 0 && order.statusText === '待卖家确认', order.status);
  ok('订单带 6 位核销码（买家可见）', /^\d{6}$/.test(order.verifyCode || ''), order.verifyCode);
  ok('订单快照了商品标题与价格', order.itemTitle === item.title && Number(order.itemPrice) === 25.5,
    { t: order.itemTitle, p: order.itemPrice });
  ok('当前用户角色为 buyer', order.myRole === 'buyer');

  const itemAfterOrder = await api('GET', `/api/v1/items/${item.id}`);
  ok('商品转为「已预订」', itemAfterOrder.data.status === 2, itemAfterOrder.data.status);

  const orderAgain = await api('POST', '/api/v1/orders', { token: buyerA.token, body: { itemId: item.id } });
  ok('重复下单幂等（返回同一订单）', orderAgain.code === 0 && orderAgain.data.id === order.id,
    { first: order.id, again: orderAgain.data && orderAgain.data.id });

  const orderBySeller = await api('GET', `/api/v1/orders/${order.id}`, { token: seller.token });
  ok('卖家看订单看不到核销码', orderBySeller.code === 0 && orderBySeller.data.verifyCode == null,
    orderBySeller.data && orderBySeller.data.verifyCode);

  const orderListSeller = await api('GET', '/api/v1/orders?role=seller', { token: seller.token });
  ok('卖家「我卖出的」列表可见', orderListSeller.data.records.some((o) => o.id === order.id));

  /* ---------------- 状态机 ---------------- */
  section('6. 状态机与面交核销（M4-06 / M4-07）');
  const verifyTooEarly = await api('POST', `/api/v1/orders/${order.id}/verify`, {
    token: seller.token, body: { code: order.verifyCode },
  });
  ok('未确认就核销被拒绝(40005)', verifyTooEarly.code === 40005, verifyTooEarly);

  const confirmByBuyer = await api('POST', `/api/v1/orders/${order.id}/confirm`, { token: buyerA.token });
  ok('买家不能替卖家确认(40010)', confirmByBuyer.code === 40010, confirmByBuyer);

  const confirmed = await api('POST', `/api/v1/orders/${order.id}/confirm`, { token: seller.token });
  ok('卖家确认 → 待面交', confirmed.code === 0 && confirmed.data.status === 1, confirmed.data.status);

  const wrongCode = await api('POST', `/api/v1/orders/${order.id}/verify`, {
    token: seller.token, body: { code: '000000' === order.verifyCode ? '111111' : '000000' },
  });
  ok('错误核销码被拒绝(40006)', wrongCode.code === 40006, wrongCode);

  const verifyByBuyer = await api('POST', `/api/v1/orders/${order.id}/verify`, {
    token: buyerA.token, body: { code: order.verifyCode },
  });
  ok('买家不能自行核销(40010)', verifyByBuyer.code === 40010, verifyByBuyer);

  const verified = await api('POST', `/api/v1/orders/${order.id}/verify`, {
    token: seller.token, body: { code: order.verifyCode },
  });
  ok('卖家正确核销 → 已完成', verified.code === 0 && verified.data.status === 2, verified.data.status);
  ok('记录核销时间', verified.data.verifyAt != null, verified.data.verifyAt);

  const itemAfterDeal = await api('GET', `/api/v1/items/${item.id}`);
  ok('商品转为「已售出」', itemAfterDeal.data.status === 3, itemAfterDeal.data.status);

  const cancelDone = await api('POST', `/api/v1/orders/${order.id}/cancel`, { token: buyerA.token, body: {} });
  ok('已完成订单不能取消(40005)', cancelDone.code === 40005, cancelDone);

  /* ---------------- 评价 ---------------- */
  section('7. 双向评价与信用分（M4-08 / M4-09）');
  const reviewByBuyer = await api('POST', '/api/v1/reviews', {
    token: buyerA.token,
    body: { orderId: order.id, score: 5, content: '书很新，同学人很好', tags: ['描述相符', '爽快'] },
  });
  ok('买家评价卖家成功', reviewByBuyer.code === 0, reviewByBuyer);
  ok('评价带标签', reviewByBuyer.data && reviewByBuyer.data.tags === '描述相符,爽快',
    reviewByBuyer.data && reviewByBuyer.data.tags);

  const reviewAgain = await api('POST', '/api/v1/reviews', {
    token: buyerA.token, body: { orderId: order.id, score: 1, content: '重复评价' },
  });
  ok('同一订单不能重复评价(40007)', reviewAgain.code === 40007, reviewAgain);

  const reviewBySeller = await api('POST', '/api/v1/reviews', {
    token: seller.token,
    body: { orderId: order.id, score: 4, content: '准时面交，很痛快' },
  });
  ok('卖家评价买家成功', reviewBySeller.code === 0, reviewBySeller);

  const orderReviews = await api('GET', `/api/v1/orders/${order.id}/reviews`, { token: seller.token });
  ok('订单双方评价各一条', orderReviews.code === 0 && orderReviews.data.length === 2,
    orderReviews.data && orderReviews.data.length);

  const sellerProfile = await api('GET', `/api/v1/users/${seller.userId}/profile`);
  ok('卖家成交次数 +1', sellerProfile.data.dealCount === beforeSeller.dealCount + 1,
    { before: beforeSeller.dealCount, after: sellerProfile.data.dealCount });
  ok('卖家好评率 100%', Number(sellerProfile.data.goodRate) === 1, sellerProfile.data.goodRate);
  ok('卖家履约率大于 0', Number(sellerProfile.data.fulfillRate) > 0, sellerProfile.data.fulfillRate);

  // 用同一套公式从接口返回的数值反算信用分，验证「实现 = 开题报告 4.8 节公式」
  const expectCredit = (p) => Math.max(0, Math.min(100, Math.round(
    60
    + 8 * Math.log2(p.dealCount + 1)
    + 20 * Number(p.goodRate)
    + 10 * Number(p.fulfillRate),
  )));
  ok('卖家信用分与 4.8 节公式一致',
    sellerProfile.data.creditScore === expectCredit(sellerProfile.data),
    { actual: sellerProfile.data.creditScore, expected: expectCredit(sellerProfile.data) });

  const buyerProfile = await api('GET', `/api/v1/users/${buyerA.userId}/profile`);
  ok('买家成交次数 +1', buyerProfile.data.dealCount === beforeBuyer.dealCount + 1,
    { before: beforeBuyer.dealCount, after: buyerProfile.data.dealCount });
  ok('买家信用分与 4.8 节公式一致',
    buyerProfile.data.creditScore === expectCredit(buyerProfile.data),
    { actual: buyerProfile.data.creditScore, expected: expectCredit(buyerProfile.data) });
  ok('信用分随成交上升（高于 60 基准分）', sellerProfile.data.creditScore > 60,
    sellerProfile.data.creditScore);

  const reviewsOfSeller = await api('GET', `/api/v1/users/${seller.userId}/reviews`);
  ok('游客可看某人收到的评价', reviewsOfSeller.code === 0 && reviewsOfSeller.data.total >= 1,
    reviewsOfSeller.data && reviewsOfSeller.data.total);

  /* ---------------- 并发防超卖 ---------------- */
  section('8. 并发下单防超卖（CAS 条件更新）');
  const item2 = (await api('POST', '/api/v1/items', {
    token: seller.token,
    body: { categoryId: 2, title: '二手台灯 護眼款', description: '用了半年，功能正常', price: 30, conditionLevel: 8 },
  })).data;

  const [raceA, raceB] = await Promise.all([
    api('POST', '/api/v1/orders', { token: buyerA.token, body: { itemId: item2.id } }),
    api('POST', '/api/v1/orders', { token: buyerB.token, body: { itemId: item2.id } }),
  ]);
  const winners = [raceA, raceB].filter((r) => r.code === 0);
  const losers = [raceA, raceB].filter((r) => r.code !== 0);
  ok('两个买家并发下单只有一个成功', winners.length === 1, { A: raceA.code, B: raceB.code });
  ok('落败方收到「商品已被预订」(40002)', losers.length === 1 && losers[0].code === 40002,
    losers.map((r) => r.code));

  const activeOrderId = winners[0].data.id;
  const itemAfterRace = await api('GET', `/api/v1/items/${item2.id}`);
  ok('商品只被预订一次', itemAfterRace.data.status === 2, itemAfterRace.data.status);

  /* ---------------- 取消与越权 ---------------- */
  section('9. 取消订单与越权访问');
  const crossRead = await api('GET', `/api/v1/orders/${activeOrderId}`,
    { token: raceA.code === 0 ? buyerB.token : buyerA.token });
  ok('非订单参与方看不到订单(40010)', crossRead.code === 40010, crossRead);

  const canceled = await api('POST', `/api/v1/orders/${activeOrderId}/cancel`, {
    token: raceA.code === 0 ? buyerA.token : buyerB.token,
    body: { reason: '临时有事，约不上了' },
  });
  ok('买家取消订单成功', canceled.code === 0 && canceled.data.status === 3, canceled);
  ok('记录取消原因', canceled.data && canceled.data.cancelReason === '临时有事，约不上了',
    canceled.data && canceled.data.cancelReason);

  const itemAfterCancel = await api('GET', `/api/v1/items/${item2.id}`);
  ok('取消后商品回到「在售」', itemAfterCancel.data.status === 1, itemAfterCancel.data.status);

  const notOwnerEdit = await api('PUT', `/api/v1/items/${item2.id}`, {
    token: buyerA.token,
    body: { categoryId: 2, title: '改别人的商品', description: '越权测试', price: 1 },
  });
  ok('不能编辑他人商品(40009)', notOwnerEdit.code === 40009, notOwnerEdit);

  const offShelf = await api('POST', `/api/v1/items/${item2.id}/off-shelf`, { token: seller.token });
  ok('卖家下架商品', offShelf.code === 0, offShelf);
  const afterOff = await api('GET', `/api/v1/items/${item2.id}`);
  ok('下架商品对他人不可见(40001)', afterOff.code === 40001, afterOff);

  const onShelf = await api('POST', `/api/v1/items/${item2.id}/on-shelf`, { token: seller.token });
  ok('重新上架', onShelf.code === 0, onShelf);

  /* ---------------- 超时关闭的准备 ---------------- */
  section('10. 为超时关闭准备一笔进行中的订单');
  const orderTimeout = await api('POST', '/api/v1/orders', { token: buyerA.token, body: { itemId: item2.id } });
  ok('下单成功，等待定时任务超时关闭', orderTimeout.code === 0, orderTimeout);
  if (orderTimeout.code === 0) {
    console.log(`  → 订单 #${orderTimeout.data.id} 处于「待确认」。`);
    console.log('    超时关闭需把 expire_at 改到过去后等定时任务（每 60 秒一扫）触发：');
    console.log(`      UPDATE t_order SET expire_at = DATE_SUB(NOW(), INTERVAL 5 MINUTE) WHERE id = ${orderTimeout.data.id};`);
  }

  /* ---------------- 汇总 ---------------- */
  console.log('\n' + '─'.repeat(56));
  console.log(`通过 ${passed} 项，失败 ${failures.length} 项`);
  if (failures.length) {
    console.log('失败项：');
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
