/**
 * 后端地址的「运行时解析」。
 *
 * config.js 里可能配了多个候选地址（电脑在几个校园网之间横跳，IP 天天变）。
 * 这里负责：
 *   ① 记住上次连通的那个（存在本地缓存里，下次启动先用它）；
 *   ② 连不上时按顺序换下一个候选；
 *   ③ 告诉别处「当前到底该用哪个地址」（图片地址要靠它拼）。
 */
const config = require('../config.js');

const STORAGE_KEY = 'campus_base_url';

let current = '';

/** 所有候选地址，去重且去掉空值 */
function allHosts() {
  const list = (config.LAN_HOSTS && config.LAN_HOSTS.length
    ? config.LAN_HOSTS
    : [config.BASE_URL]
  ).filter(Boolean);
  return list.filter((host, index) => list.indexOf(host) === index);
}

/** 当前生效的地址 */
function getBase() {
  if (current) {
    return current;
  }
  try {
    const saved = wx.getStorageSync(STORAGE_KEY);
    if (saved && allHosts().indexOf(saved) >= 0) {
      current = saved;
      return current;
    }
  } catch (e) {
    // 某些环境（比如 Node 测试桩）没有 storage，直接忽略
  }
  current = config.BASE_URL;
  return current;
}

/** 记下能用的地址，下次优先用它 */
function setBase(host) {
  if (!host || host === current) {
    return;
  }
  current = host;
  try {
    wx.setStorageSync(STORAGE_KEY, host);
  } catch (e) {
    // 忽略
  }
}

/**
 * 依次要尝试的地址：当前地址排第一，其余候选跟在后面。
 * 当前地址已经连不上时，用它来逐个重试。
 */
function hostsToTry() {
  const currentHost = getBase();
  return [currentHost].concat(allHosts().filter((host) => host !== currentHost));
}

/** 把所有候选都试完还是失败时，清掉缓存，下次从配置的第一项重新开始 */
function clearBase() {
  current = '';
  try {
    wx.removeStorageSync(STORAGE_KEY);
  } catch (e) {
    // 忽略
  }
}

module.exports = {
  getBase,
  setBase,
  hostsToTry,
  allHosts,
  clearBase,
};
