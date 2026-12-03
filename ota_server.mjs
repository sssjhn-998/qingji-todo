import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const otaDir = path.join(__dirname, 'ota_release');
const port = Number(process.env.OTA_PORT || 8088);

function getLanIp() {
  const nets = os.networkInterfaces();
  for (const name of Object.keys(nets)) {
    for (const net of nets[name] || []) {
      if (net.family === 'IPv4' && !net.internal && !net.address.startsWith('169.254.')) {
        return net.address;
      }
    }
  }
  return '127.0.0.1';
}

function refreshManifest(lanIp) {
  if (!fs.existsSync(otaDir)) {
    throw new Error(`未找到 ${otaDir} 目录，请先运行 build_apk.ps1`);
  }
  const apks = fs.readdirSync(otaDir)
    .filter((f) => f.endsWith('.apk'))
    .map((f) => ({ name: f, mtime: fs.statSync(path.join(otaDir, f)).mtimeMs }))
    .sort((a, b) => b.mtime - a.mtime);

  const manifestPath = path.join(otaDir, 'version.json');
  if (apks.length > 0 && fs.existsSync(manifestPath)) {
    const latestApk = apks[0].name;
    const apkPath = path.join(otaDir, latestApk);
    const sha256 = crypto.createHash('sha256').update(fs.readFileSync(apkPath)).digest('hex');
    const json = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
    json.apkUrl = `http://${lanIp}:${port}/${encodeURIComponent(latestApk)}`;
    json.sha256 = sha256;
    fs.writeFileSync(manifestPath, JSON.stringify(json, null, 2), 'utf8');
    return { latestApk, versionName: json.versionName, versionCode: json.versionCode };
  }
  return null;
}

const lanIp = getLanIp();
const info = refreshManifest(lanIp);

const server = http.createServer((req, res) => {
  const urlPath = decodeURIComponent((req.url || '/').split('?')[0]).replace(/^\/+/, '');
  const targetName = urlPath || 'version.json';
  const fullPath = path.join(otaDir, path.basename(targetName));

  if (!fs.existsSync(fullPath) || fs.statSync(fullPath).isDirectory()) {
    res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Not Found');
    console.log(`[404] /${targetName}`);
    return;
  }

  const stat = fs.statSync(fullPath);
  const contentType = fullPath.endsWith('.json')
    ? 'application/json; charset=utf-8'
    : 'application/vnd.android.package-archive';

  res.writeHead(200, {
    'Content-Type': contentType,
    'Content-Length': stat.size,
    'Cache-Control': 'no-store'
  });
  fs.createReadStream(fullPath).pipe(res);
  console.log(`[200] /${targetName} (${stat.size} bytes)`);
});

server.listen(port, '0.0.0.0', () => {
  console.log('==================================================');
  console.log('轻记待办本地 OTA 无线升级服务已启动');
  if (info) {
    console.log(`当前分发版本: v${info.versionName} (code ${info.versionCode}) - ${info.latestApk}`);
  }
  console.log(`手机端填写地址: http://${lanIp}:${port}/version.json`);
  console.log('==================================================');
});
