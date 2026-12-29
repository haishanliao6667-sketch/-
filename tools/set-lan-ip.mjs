#!/usr/bin/env node
/**
 * 一键把小程序的后端地址改成电脑的局域网 IP。
 *
 * 为什么需要它：手机真机预览时，127.0.0.1 指的是手机自己，必须换成电脑的局域网 IP。
 * 而 IP 是 DHCP 分的，换个 WiFi 就变，手改容易忘、也容易改错地方。
 *
 * 用法：
 *   node tools/set-lan-ip.mjs                # 自动挑一个最像局域网地址的 IP 并写入
 *   node tools/set-lan-ip.mjs 192.168.1.23   # 手动指定
 *   node tools/set-lan-ip.mjs --dry-run      # 只打印检测结果，不改文件
 *
 * 改完记得：重启后端不需要，但要回开发者工具重新编译/预览。
 * 图片地址不用管 —— 后端 campus.upload.public-base=auto 会跟着请求的 Host 走。
 */

import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import dgram from 'node:dgram';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const CONFIG = path.join(__dirname, '..', 'campus-market-miniprogram', 'config.js');

/**
 * 找出「走默认路由」的那张网卡的地址 —— 这才是手机该连的地址。
 *
 * 做法是建一个 UDP socket 往公网地址「connect」一下再读本地地址。
 * UDP connect 不发包，只是让内核选路，所以离线也能用。
 *
 * 为什么必须这么做：电脑可能同时有多张网卡（例如以太网无网关、WLAN 有网关），
 * 仅按网段排序可能挑错，手机就连不上。
 */
function primaryAddress() {
  return new Promise((resolve) => {
    const socket = dgram.createSocket('udp4');
    let done = false;
    const finish = (value) => {
      if (done) return;
      done = true;
      try {
        socket.close();
      } catch (e) {
        /* ignore */
      }
      resolve(value);
    };
    socket.on('error', () => finish(null));
    try {
      socket.connect(53, '223.5.5.5', () => {
        try {
          finish(socket.address().address);
        } catch (e) {
          finish(null);
        }
      });
    } catch (e) {
      finish(null);
    }
    setTimeout(() => finish(null), 800);
  });
}

/** 候选打分：越像家用/校园局域网，分越高 */
function score(ip) {
  if (ip.startsWith('169.254.')) return -1;              // 链路本地，没用
  if (ip.startsWith('192.168.')) return 100;             // 典型家用路由器
  if (ip.startsWith('10.')) return 90;                   // 校园/企业内网
  if (/^172\.(1[6-9]|2\d|3[01])\./.test(ip)) return 80;  // 172.16-31
  if (/^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\./.test(ip)) return 70; // 100.64/10 CGNAT，校园网常见
  return 10;
}

function candidateAddresses() {
  const result = [];
  const interfaces = os.networkInterfaces();
  for (const [name, list] of Object.entries(interfaces)) {
    for (const item of list || []) {
      if (item.family !== 'IPv4' || item.internal) continue;
      result.push({ name, ip: item.address, score: score(item.address) });
    }
  }
  return result.filter((x) => x.score > 0).sort((a, b) => b.score - a.score);
}

async function main() {
  const args = process.argv.slice(2);
  const dryRun = args.includes('--dry-run') || args.includes('-n');
  // 只把「不像参数」的那个当成 IP；避免 --dry-run 被误判成地址
  const explicit = args.find((a) => !a.startsWith('-'));
  const candidates = candidateAddresses();
  const outbound = await primaryAddress();

  if (dryRun) {
    console.log('（--dry-run：只看不改）');
  }
  if (outbound) {
    console.log(`默认路由网卡地址：${outbound}`);
  }
  if (candidates.length > 1) {
    console.log('全部候选：');
    candidates.forEach((c, i) => console.log(`  ${i + 1}. ${c.ip}  (${c.name})`));
  }

  let ip = explicit;
  if (!ip && outbound && !outbound.startsWith('127.') && !outbound.startsWith('169.254.')) {
    // 优先用默认路由那张网卡，这几乎一定是手机该连的地址
    ip = outbound;
  }
  if (!ip) {
    if (candidates.length === 0) {
      console.error('✗ 没找到可用的局域网 IPv4，请手动传一个：node tools/set-lan-ip.mjs 192.168.x.x');
      process.exitCode = 1;
      return;
    }
    ip = candidates[0].ip;
  }

  if (!/^\d{1,3}(\.\d{1,3}){3}$/.test(ip)) {
    console.error(`✗ 不像是 IPv4：${ip}`);
    process.exitCode = 1;
    return;
  }

  if (dryRun) {
    console.log(`✓ 会用 http://${ip}:8090（未写入文件）`);
    return;
  }

  const source = fs.readFileSync(CONFIG, 'utf8');
  const primary = `http://${ip}:8090`;

  // 保留以前见过的地址做备用：IP 会在几个校园网之间横跳，
  // 留着旧地址，小程序连不上时会自动换着试（见 utils/base.js）。
  const existing = [];
  const blockMatch = source.match(/const LAN_HOSTS = \[([\s\S]*?)\];/);
  if (blockMatch) {
    for (const quoted of blockMatch[1].matchAll(/'([^']+)'/g)) {
      existing.push(quoted[1]);
    }
  }
  const hosts = [primary]
    .concat(existing.filter((host) => host !== primary))
    .slice(0, 4);

  const block = `const LAN_HOSTS = [\n${hosts.map((host) => `  '${host}',`).join('\n')}\n];`;
  let replaced = source;
  if (blockMatch) {
    replaced = source.replace(blockMatch[0], block);
  } else {
    console.error('✗ config.js 里没找到 LAN_HOSTS 数组，请手动改');
    process.exitCode = 1;
    return;
  }
  if (replaced === source && !source.includes(primary)) {
    console.error('✗ config.js 替换失败，请手动改');
    process.exitCode = 1;
    return;
  }
  fs.writeFileSync(CONFIG, replaced, 'utf8');

  console.log(`✓ 小程序后端地址已改为 ${primary}`);
  if (hosts.length > 1) {
    console.log(`  备用地址 ${hosts.length - 1} 个：${hosts.slice(1).join('  ')}`);
  }
  console.log(`  文件：${CONFIG}`);
  console.log('');
  console.log('接下来：');
  console.log('  1) 微信开发者工具里重新编译');
  console.log('  2) 手机与电脑连同一个 WiFi，扫码预览');
  console.log('  3) 手机上点右上角「…」→ 打开调试');
  console.log('');
  console.log('手机连不上时，先用手机浏览器打开：');
  console.log(`  ${primary}/api/v1/campuses`);
  console.log('能出 JSON 才说明网络通；不通多半是防火墙或不在同一网段。');
}

main();
