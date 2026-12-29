/**
 * 图片选择与上传。
 *
 * 后端的约束（campus.upload.*）：
 *   - 只收 jpeg / png / webp
 *   - 单张 ≤ 500KB
 *   - 每人每天 ≤ 50 张
 *
 * 选图时就用 chooseMedia 的 sizeType: ['compressed'] 让微信先压一遍，
 * 传之前再本地挡一道体积，避免每次都白跑一趟网络才被后端拒。
 */
const request = require('./request.js');
const base = require('./base.js');

/** 与后端 campus.upload.max-size-kb 保持一致 */
const MAX_KB = 500;

/**
 * 选图。
 * @param {number} remain 还能再选几张（总数上限由调用方控制，通常 9）
 * @returns {Promise<Array<{path: string, size: number}>>}
 */
function pickImages(remain) {
  return new Promise((resolve, reject) => {
    if (remain <= 0) {
      resolve([]);
      return;
    }
    wx.chooseMedia({
      count: Math.min(remain, 9),
      mediaType: ['image'],
      sizeType: ['compressed'],
      sourceType: ['album', 'camera'],
      success(res) {
        const files = (res.tempFiles || []).map((f) => ({
          path: f.tempFilePath,
          size: f.size || 0,
        }));
        resolve(files);
      },
      fail(err) {
        // 用户主动取消不算错误
        if (err && String(err.errMsg || '').indexOf('cancel') >= 0) {
          resolve([]);
          return;
        }
        reject(err);
      },
    });
  });
}

/** 传一张，返回后端给的对象（含 path 与 url） */
function uploadOne(filePath) {
  return new Promise((resolve, reject) => {
    const token = request.getToken();
    const header = {};
    if (token) {
      header.Authorization = 'Bearer ' + token;
    }
    wx.uploadFile({
      url: base.getBase() + '/api/v1/uploads',
      filePath,
      name: 'file',
      header,
      success(res) {
        let body;
        try {
          body = JSON.parse(res.data);
        } catch (e) {
          body = {};
        }
        if (res.statusCode === 401 || body.code === 10002) {
          request.clearToken();
          reject(new Error('请先登录'));
          return;
        }
        if (body.code === 0 && body.data) {
          resolve(body.data);
          return;
        }
        wx.showToast({ title: body.message || '上传失败', icon: 'none' });
        reject(new Error(body.message || 'upload failed'));
      },
      fail(err) {
        wx.showToast({ title: '上传失败，检查网络', icon: 'none' });
        reject(err);
      },
    });
  });
}

/**
 * 批量上传：先本地挡体积，再一张张传。
 * 依次传而不是并发，避免校园网下同时开九个请求全超时。
 *
 * @param {Array<{path:string,size:number}>} files
 * @param {(done:number,total:number)=>void} onProgress
 * @returns {Promise<string[]>} 入库用的**相对路径**列表（换 IP 不受影响）
 */
async function uploadMany(files, onProgress) {
  const paths = [];
  const total = files.length;
  for (let i = 0; i < total; i += 1) {
    const file = files[i];
    if (file.size && file.size > MAX_KB * 1024) {
      wx.showToast({ title: '第 ' + (i + 1) + ' 张超过 ' + MAX_KB + 'KB，已跳过', icon: 'none' });
      continue;
    }
    if (onProgress) {
      onProgress(i, total);
    }
    try {
      const data = await uploadOne(file.path);
      // 存相对路径；没有 path 字段的老后端则退回绝对地址
      paths.push(data.path || data.url);
    } catch (e) {
      // 单张失败不打断整体，至少把成功的传上去
      continue;
    }
  }
  if (onProgress) {
    onProgress(total, total);
  }
  return paths;
}

module.exports = { pickImages, uploadOne, uploadMany, MAX_KB };
