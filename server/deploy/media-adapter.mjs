import http from 'node:http';

const PORT = Number(process.env.PORT || 8890);
const MEDIA = process.env.MEDIA_UPSTREAM || 'http://127.0.0.1:8889';
const HLS = process.env.HLS_UPSTREAM || 'http://127.0.0.1:8888';

function cors(res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET,POST,OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization');
  res.setHeader('Access-Control-Expose-Headers', 'Location');
}

function send(res, status, body, headers = {}) {
  cors(res);
  res.writeHead(status, headers);
  res.end(body);
}

async function proxySignal(req, res, kind) {
  const url = new URL(req.url, 'http://localhost');
  const app = url.searchParams.get('app') || 'live';
  const stream = url.searchParams.get('stream');
  if (!stream) return send(res, 400, 'missing stream');
  const target = `${MEDIA}/${encodeURIComponent(app)}/${encodeURIComponent(stream)}/${kind}`;
  const chunks = [];
  for await (const chunk of req) chunks.push(chunk);
  const body = Buffer.concat(chunks);
  try {
    const upstream = await fetch(target, {
      method: 'POST',
      headers: { 'Content-Type': req.headers['content-type'] || 'application/sdp' },
      body
    });
    const text = await upstream.text();
    const headers = { 'Content-Type': upstream.headers.get('content-type') || 'application/sdp' };
    const location = upstream.headers.get('location');
    if (location) headers.Location = location;
    send(res, upstream.status, text, headers);
  } catch (e) {
    send(res, 502, 'media server unavailable: ' + e.message);
  }
}

function rewritePlaylist(text, room) {
  return text.split('\n').map((line) => {
    const t = line.trim();
    if (!t) return line;
    if (t.startsWith('#')) {
      // 标签内的 URI="..."（如 EXT-X-MEDIA、EXT-X-MAP）也要改写到本房间目录
      return line.replace(/URI="([^"]+)"/g, (m, uri) => {
        if (/^(https?:)?\/\//i.test(uri) || uri.startsWith('/hls/')) return m;
        return `URI="/hls/${room}/${uri.replace(/^\//, '')}"`;
      });
    }
    return `/hls/${room}/${t.replace(/^\//, '')}`;
  }).join('\n');
}

// 把后端生成的 /hls/ROOM5.m3u8 或 /hls/ROOM5/xxx 映射到 MediaMTX 的 /live/ROOM5/*
function buildUpstream(room, rest, searchParams) {
  const target = new URL(`${HLS}/live/${encodeURIComponent(room)}/${rest}`);
  for (const [k, v] of searchParams) target.searchParams.set(k, v);
  // MediaMTX 的 HLS 有 cookie 探针，直接带参数可省掉 302 跳转
  target.searchParams.set('cookieCheck', '1');
  return target.toString();
}

async function proxyHlsPlaylist(res, room, rest, searchParams) {
  try {
    const upstream = await fetch(buildUpstream(room, rest, searchParams));
    const text = await upstream.text();
    const body = upstream.ok ? rewritePlaylist(text, room) : text;
    send(res, upstream.status, body, {
      'Content-Type': 'application/vnd.apple.mpegurl',
      'Cache-Control': 'no-store'
    });
  } catch (e) {
    send(res, 502, 'media server unavailable: ' + e.message);
  }
}

async function proxyHlsSegment(res, room, rest, searchParams) {
  try {
    const upstream = await fetch(buildUpstream(room, rest, searchParams));
    const buf = Buffer.from(await upstream.arrayBuffer());
    send(res, upstream.status, buf, {
      'Content-Type': upstream.headers.get('content-type') || 'application/octet-stream',
      'Cache-Control': 'no-store'
    });
  } catch (e) {
    send(res, 502, 'media server unavailable: ' + e.message);
  }
}

const server = http.createServer(async (req, res) => {
  if (req.method === 'OPTIONS') {
    cors(res);
    res.writeHead(204);
    res.end();
    return;
  }
  const url = new URL(req.url, 'http://localhost');
  const path = url.pathname;

  if (req.method === 'POST' && (path === '/whip' || path === '/whip/')) return proxySignal(req, res, 'whip');
  if (req.method === 'POST' && (path === '/whep' || path === '/whep/')) return proxySignal(req, res, 'whep');

  if (req.method === 'GET') {
    const match = path.match(/^\/hls\/([^/]+?)(?:\.m3u8)?(?:\/(.*))?$/);
    if (match) {
      const room = match[1];
      const rest = match[2] || 'index.m3u8';
      if (rest.endsWith('.m3u8')) return proxyHlsPlaylist(res, room, rest, url.searchParams);
      return proxyHlsSegment(res, room, rest, url.searchParams);
    }
  }

  send(res, 404, 'not found');
});

server.listen(PORT, '127.0.0.1', () => {
  console.log(`Media adapter running at http://127.0.0.1:${PORT}`);
});
