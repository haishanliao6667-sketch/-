/**
 * 时间与数字格式化。
 *
 * 后端返回的时间是 "2026-10-30 21:13:50"（jackson 已按 Asia/Shanghai 配置），
 * iOS 不认带空格的格式，所以这里统一把 "-" 换成 "/" 再交给 Date。
 */
function toDate(value) {
  if (!value) {
    return null;
  }
  if (value instanceof Date) {
    return value;
  }
  const normalized = String(value).replace(/-/g, '/').replace(/\.\d+Z?$/, '');
  const date = new Date(normalized);
  return Number.isNaN(date.getTime()) ? null : date;
}

/** 相对时间：刚刚 / 5 分钟前 / 3 小时前 / 昨天 / 10-28 */
function timeAgo(value) {
  const date = toDate(value);
  if (!date) {
    return '';
  }
  const diff = Date.now() - date.getTime();
  const minute = 60 * 1000;
  const hour = 60 * minute;
  const day = 24 * hour;

  if (diff < minute) {
    return '刚刚';
  }
  if (diff < hour) {
    return Math.floor(diff / minute) + ' 分钟前';
  }
  if (diff < day) {
    return Math.floor(diff / hour) + ' 小时前';
  }
  if (diff < 2 * day) {
    return '昨天';
  }
  if (diff < 7 * day) {
    return Math.floor(diff / day) + ' 天前';
  }
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const dayOfMonth = String(date.getDate()).padStart(2, '0');
  return month + '-' + dayOfMonth;
}

/** 价格：25.5 → 25.5，30 → 30 */
function price(value) {
  const num = Number(value);
  if (Number.isNaN(num)) {
    return '—';
  }
  return Number.isInteger(num) ? String(num) : num.toFixed(2);
}

/** 大数字：1234 → 1234，12345 → 1.2 万 */
function compactNumber(value) {
  const num = Number(value) || 0;
  if (num < 10000) {
    return String(num);
  }
  return (num / 10000).toFixed(1) + ' 万';
}

module.exports = { timeAgo, price, compactNumber, toDate };
