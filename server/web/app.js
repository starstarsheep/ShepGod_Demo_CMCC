(() => {
  'use strict';

  const cfg = window.LIVE_CONFIG || { apiBase: 'http://localhost:8080', defaultApiBase: 'http://localhost:8080' };
  const $ = (sel, root = document) => root.querySelector(sel);
  const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));

  const ICON = {
    search: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>',
    heart: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.6l-1-1a5.5 5.5 0 0 0-7.8 7.8l1 1L12 21l7.8-7.6 1-1a5.5 5.5 0 0 0 0-7.8z"/></svg>',
    eye: '<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/></svg>',
    play: '<svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z"/></svg>',
    camera: '<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M23 7l-7 5 7 5V7z"/><rect x="1" y="5" width="15" height="14" rx="2"/></svg>',
    chart: '<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M3 3v18h18"/><path d="M7 14l4-4 3 3 5-6"/></svg>',
    users: '<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>'
  };

  const state = {
    token: localStorage.getItem('live_token') || '',
    user: null,
    home: null,
    room: null,
    ws: null,
    wsRoomId: null,
    wsManualClose: false,
    pingTimer: null,
    chatColor: '#FFFFFF',
    chatTtlSeconds: 5,
    likeQueueRoomId: null,
    likeQueueAmount: 0,
    likeTimer: null,
    whip: null,
    searchTimer: null
  };

  const PALETTE = [
    ['#1b2a4a', '#33518a'],
    ['#232a52', '#4a5f9e'],
    ['#1d3550', '#2f6f8f'],
    ['#2a2350', '#5a4a8a'],
    ['#16233f', '#3c4f7d'],
    ['#243b55', '#4b6a9b'],
    ['#2b2440', '#4d3f6e'],
    ['#1a2f45', '#376b7a']
  ];

  const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const fmt = (n) => {
    n = Number(n || 0);
    if (n >= 100000000) return (n / 100000000).toFixed(1) + '亿';
    if (n >= 10000) return (n / 10000).toFixed(1) + '万';
    return String(n);
  };
  const initial = (v) => {
    const s = String(v || '?').trim();
    return s ? Array.from(s)[0].toUpperCase() : '?';
  };
  const coverStyle = (id) => {
    const p = PALETTE[Math.abs(Number(id) || 0) % PALETTE.length];
    return `background:linear-gradient(135deg,${p[0]},${p[1]})`;
  };
  const statusText = (s) => ({ LIVE: '直播中', OFFLINE: '未开播', CLOSED: '已结束' }[s] || s || '未知');
  const statusBadge = (s) => {
    const cls = s === 'LIVE' ? 'live' : s === 'CLOSED' ? 'closed' : 'offline';
    return `<span class="badge ${cls}">${s === 'LIVE' ? '<span class="dot"></span>' : ''}${statusText(s)}</span>`;
  };
  const roleText = (r) => ({ USER: '观众', STREAMER: '主播', ADMIN: '管理员' }[r] || r || '观众');
  const dateText = (s) => (s ? String(s).replace('T', ' ').slice(0, 16) : '—');

  class ApiError extends Error {
    constructor(message, code, data) {
      super(message || '请求失败');
      this.code = code;
      this.data = data;
    }
  }

  async function api(path, options = {}) {
    const { method = 'GET', body, auth = true } = options;
    const headers = { Accept: 'application/json' };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (auth && state.token) headers.Authorization = `Bearer ${state.token}`;
    let res;
    try {
      res = await fetch(cfg.apiBase + path, {
        method,
        headers,
        body: body !== undefined ? JSON.stringify(body) : undefined
      });
    } catch (e) {
      throw new ApiError('无法连接后端，请确认服务已启动且 API 地址正确', 'NETWORK');
    }
    let payload = null;
    try { payload = await res.json(); } catch (e) { /* empty body */ }
    if (res.status === 401) {
      clearAuth();
      throw new ApiError('登录已过期，请重新登录', 40101);
    }
    if (res.status === 403) throw new ApiError('没有权限执行该操作', 40301);
    if (!res.ok) throw new ApiError((payload && payload.message) || `请求失败 (${res.status})`, (payload && payload.code) || res.status, payload && payload.data);
    if (payload && typeof payload.code === 'number' && payload.code !== 0) {
      throw new ApiError(payload.message || '请求失败', payload.code, payload.data);
    }
    return payload ? payload.data : null;
  }

  function toast(message, type = 'info') {
    const root = $('#toast-root');
    if (!root) return;
    const el = document.createElement('div');
    el.className = `toast ${type}`;
    el.textContent = message;
    root.appendChild(el);
    setTimeout(() => {
      el.style.opacity = '0';
      el.style.transform = 'translateX(12px)';
      el.style.transition = '0.2s ease';
      setTimeout(() => el.remove(), 220);
    }, 3200);
  }

  function clearAuth() {
    state.token = '';
    state.user = null;
    try { localStorage.removeItem('live_token'); } catch (e) { /* ignore */ }
    renderAuthArea();
  }

  function showModal(html, options = {}) {
    const root = $('#modal-root');
    const wide = options.wide ? ' wide' : '';
    root.innerHTML = `<div class="modal-backdrop" role="dialog" aria-modal="true"><div class="modal${wide}">${html}</div></div>`;
    const backdrop = root.firstElementChild;
    const close = () => {
      root.innerHTML = '';
      document.removeEventListener('keydown', onKey);
      if (options.onClose) options.onClose();
    };
    const onKey = (e) => { if (e.key === 'Escape') close(); };
    document.addEventListener('keydown', onKey);
    backdrop.addEventListener('click', (e) => { if (e.target === backdrop) close(); });
    $$('[data-close]', root).forEach((b) => b.addEventListener('click', close));
    return { root, close };
  }

  function modalShell(title, body, actions = '') {
    return `<div class="modal-head"><h3>${esc(title)}</h3><button class="modal-close" data-close aria-label="关闭">×</button></div>
      <div class="modal-body">${body}</div>${actions ? `<div class="modal-actions">${actions}</div>` : ''}`;
  }

  function renderAuthArea() {
    const el = $('#auth-area');
    if (!el) return;
    if (state.user) {
      const name = state.user.nickname || state.user.username;
      const avatar = state.user.avatar
        ? `<img src="${esc(state.user.avatar)}" alt="">`
        : esc(initial(name));
      el.innerHTML = `<a class="user-chip" href="#/me" title="个人中心">
        <span class="avatar">${avatar}</span>
        <span>${esc(name)}</span>
        <span class="role-tag">${roleText(state.user.role)}</span>
      </a>`;
    } else {
      el.innerHTML = `<button class="btn btn-sm btn-ghost" id="login-btn">登录</button>
        <button class="btn btn-sm btn-primary" id="register-btn">注册</button>`;
      $('#login-btn').addEventListener('click', () => openAuth('login'));
      $('#register-btn').addEventListener('click', () => openAuth('register'));
    }
    // 只展示当前身份可用的入口，避免点进去才发现无权访问
    const adminLink = $('[data-nav="admin"]');
    const studioLink = $('[data-nav="studio"]');
    if (adminLink) adminLink.style.display = (state.user && state.user.role === 'ADMIN') ? '' : 'none';
    if (studioLink) studioLink.style.display = (state.user && state.user.role === 'USER') ? 'none' : '';
  }

  function openAuth(mode = 'login') {
    const isLogin = mode === 'login';
    const body = isLogin
      ? `<form id="login-form">
          <div class="field"><label>账号</label><input class="input" name="username" autocomplete="username" placeholder="用户名" required></div>
          <div class="field"><label>密码</label><input class="input" type="password" name="password" autocomplete="current-password" placeholder="密码" required></div>
          <button class="btn btn-primary btn-block" type="submit">登录</button>
        </form>
        <div class="auth-switch">还没有账号？<button type="button" id="to-register">立即注册</button></div>`
      : `<form id="register-form">
          <div class="form-grid">
            <div class="field"><label>账号</label><input class="input" name="username" placeholder="3-32 位字母/数字/下划线" required></div>
            <div class="field"><label>昵称</label><input class="input" name="nickname" placeholder="展示昵称" required></div>
            <div class="field"><label>手机号</label><input class="input" name="phone" inputmode="tel" placeholder="注册绑定的手机号" required></div>
            <div class="field"><label>身份</label><select class="select" name="role"><option value="USER">观众</option><option value="STREAMER">主播</option></select></div>
            <div class="field full"><label>密码</label><input class="input" type="password" name="password" placeholder="至少 8 位，建议字母+数字" required></div>
          </div>
          <button class="btn btn-primary btn-block" type="submit">注册并登录</button>
        </form>
        <div class="auth-switch">已有账号？<button type="button" id="to-login">直接登录</button></div>`;

    const modal = showModal(modalShell(isLogin ? '登录' : '注册', body));
    const firstInput = modal.root.querySelector('input');
    if (firstInput) setTimeout(() => firstInput.focus(), 50);

    if (isLogin) {
      $('#to-register').addEventListener('click', () => { modal.close(); openAuth('register'); });
      $('#login-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const form = e.currentTarget;
        const btn = $('button[type=submit]', form);
        btn.disabled = true;
        btn.textContent = '登录中…';
        try {
          await doLogin(form.username.value.trim(), form.password.value);
          modal.close();
        } catch (err) {
          toast(err.message, 'error');
          btn.disabled = false;
          btn.textContent = '登录';
        }
      });
    } else {
      $('#to-login').addEventListener('click', () => { modal.close(); openAuth('login'); });
      $('#register-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const form = e.currentTarget;
        const btn = $('button[type=submit]', form);
        btn.disabled = true;
        btn.textContent = '注册中…';
        const payload = {
          username: form.username.value.trim(),
          nickname: form.nickname.value.trim(),
          phone: form.phone.value.trim(),
          password: form.password.value,
          role: form.role.value
        };
        try {
          await api('/api/auth/register', { method: 'POST', body: payload, auth: false });
          await doLogin(payload.username, payload.password);
          modal.close();
          toast('注册成功，已自动登录', 'success');
        } catch (err) {
          toast(err.message, 'error');
          btn.disabled = false;
          btn.textContent = '注册并登录';
        }
      });
    }
  }

  async function doLogin(username, password) {
    const data = await api('/api/auth/login', { method: 'POST', body: { username, password }, auth: false });
    state.token = data.token;
    state.user = data.user || null;
    try { localStorage.setItem('live_token', data.token); } catch (e) { /* ignore */ }
    if (!state.user) state.user = await api('/api/auth/me');
    renderAuthArea();
    route();
    toast('登录成功', 'success');
  }

  function openApiModal() {
    const body = `<div class="field"><label>后端 API 地址</label>
        <input class="input" id="api-input" value="${esc(cfg.apiBase)}" placeholder="http://localhost:8080">
        <span class="hint">前后端分离部署时，填写浏览器可访问的后端地址。修改后会刷新页面。</span></div>
      <div class="error-box" style="margin-top:0">当前地址：${esc(cfg.apiBase)}</div>`;
    const modal = showModal(modalShell('API 设置', body,
      '<button class="btn" data-close>取消</button><button class="btn btn-primary" id="api-save">保存并刷新</button>'));
    $('#api-save').addEventListener('click', () => {
      const value = $('#api-input').value.trim();
      try {
        cfg.setApiBase(value || cfg.defaultApiBase);
      } catch (e) {
        cfg.apiBase = (value || cfg.defaultApiBase).replace(/\/+$/, '');
      }
      location.reload();
    });
  }

  function updateNav(section) {
    $$('#nav a').forEach((a) => a.classList.toggle('active', a.dataset.nav === section));
  }

  function route() {
    closeRoomWs();
    clearChatTimers();
    window.scrollTo(0, 0);
    const raw = (location.hash || '#/').replace(/^#\/?/, '');
    const parts = raw.split('/').filter(Boolean);
    const section = parts[0] || 'home';
    updateNav(section === 'room' ? '' : section);
    if (!parts.length) return renderHome();
    if (section === 'room' && parts[1]) return renderRoom(Number(parts[1]));
    if (section === 'studio') return renderStudio();
    if (section === 'admin') return renderAdmin();
    if (section === 'me') return renderMe();
    return renderHome();
  }

  function showViewError(error, retry) {
    const view = $('#view');
    view.innerHTML = `<div class="empty">
      <strong>加载失败</strong>
      <p>${esc(error.message || '未知错误')}</p>
      <p class="hint">当前 API：${esc(cfg.apiBase)}</p>
      <div style="display:flex;gap:10px;justify-content:center;margin-top:16px;flex-wrap:wrap">
        <button class="btn" id="err-retry">重试</button>
        <button class="btn" id="err-api">修改 API 地址</button>
      </div>
    </div>`;
    $('#err-retry').addEventListener('click', () => (retry ? retry() : route()));
    $('#err-api').addEventListener('click', openApiModal);
  }

  /* ------------------------------ home ------------------------------ */

  async function renderHome() {
    const view = $('#view');
    view.innerHTML = `
      <section class="hero">
        <div class="hero-copy">
          <h1>把此刻，<em>直播</em>给世界</h1>
        </div>
        <div class="hero-actions">
          <button class="btn btn-primary" id="hero-studio">${ICON.camera} 我要开播</button>
        </div>
      </section>

      <div class="filterbar">
        <div class="search-box">${ICON.search}<input class="input" id="search-input" placeholder="搜索直播间、主播或房间号"></div>
        <div class="chips" id="category-chips"></div>
        <select class="select select-sm" id="sort-select">
          <option value="latest">最新开播</option>
          <option value="hot">最热</option>
          <option value="view">最多观看</option>
        </select>
      </div>

      <div class="section-head"><div><h2>全部直播间</h2><p id="room-summary">发现你感兴趣的房间</p></div></div>
      <div class="room-grid" id="room-grid"><div class="spinner"></div></div>
      <div class="load-more" id="load-more"></div>`;

    $('#hero-studio').addEventListener('click', () => { location.hash = '#/studio'; });
    $('#sort-select').addEventListener('change', () => {
      if (!state.home) return;
      state.home.sort = $('#sort-select').value;
      loadRooms(true);
    });
    let timer = null;
    $('#search-input').addEventListener('input', (e) => {
      clearTimeout(timer);
      timer = setTimeout(() => {
        if (!state.home) return;
        state.home.keyword = e.target.value.trim();
        loadRooms(true);
      }, 350);
    });

    try {
      const [cats, page] = await Promise.all([
        api('/api/rooms/categories'),
        api('/api/rooms?page=1&size=12&sort=latest')
      ]);
      state.home = {
        page: 1,
        size: 12,
        sort: 'latest',
        category: '',
        keyword: '',
        pages: page.pages || 0,
        total: page.total || 0,
        items: page.records || [],
        loading: false
      };
      renderCategoryChips(cats || []);
      renderHomeRooms();
    } catch (err) {
      showViewError(err, renderHome);
    }
  }

  function renderCategoryChips(categories) {
    const box = $('#category-chips');
    if (!box) return;
    const total = categories.reduce((sum, c) => sum + Number(c.roomCount || 0), 0);
    const chips = [`<button class="chip active" data-category="">全部 ${total}</button>`]
      .concat(categories.map((c) => `<button class="chip" data-category="${esc(c.category)}">${esc(c.category)} ${fmt(c.roomCount)}</button>`));
    box.innerHTML = chips.join('');
    $$('.chip', box).forEach((chip) => {
      chip.addEventListener('click', () => {
        $$('.chip', box).forEach((c) => c.classList.remove('active'));
        chip.classList.add('active');
        if (!state.home) return;
        state.home.category = chip.dataset.category || '';
        loadRooms(true);
      });
    });
  }

  async function loadRooms(reset) {
    const h = state.home;
    if (!h || h.loading) return;
    h.loading = true;
    const nextPage = reset ? 1 : h.page + 1;
    if (reset) h.items = [];
    const qs = new URLSearchParams({ page: nextPage, size: h.size, sort: h.sort });
    if (h.category) qs.set('category', h.category);
    if (h.keyword) qs.set('keyword', h.keyword);
    try {
      const page = await api('/api/rooms?' + qs.toString());
      h.pages = page.pages || 0;
      h.total = page.total || 0;
      h.page = nextPage;
      h.items = reset ? (page.records || []) : h.items.concat(page.records || []);
      renderHomeRooms();
    } catch (err) {
      toast(err.message, 'error');
      if (!h.items.length) showViewError(err, renderHome);
    } finally {
      h.loading = false;
    }
  }

  function renderHomeRooms() {
    const h = state.home;
    const grid = $('#room-grid');
    if (!h || !grid) return;
    const summary = $('#room-summary');
    if (summary) summary.textContent = `共 ${h.total} 个直播间，正在直播中的优先展示`;
    if (!h.items.length) {
      const title = h.keyword ? `没有找到与「${esc(h.keyword)}」相关的直播间`
        : h.category ? `「${esc(h.category)}」分类下暂无直播间`
        : '还没有直播间';
      const tip = h.keyword ? '换个关键词试试，或看看其他分类。' : '试试切换分类，或让主播先创建一个房间。';
      grid.innerHTML = `<div class="empty" style="grid-column:1/-1"><strong>${title}</strong><p>${tip}</p></div>`;
    } else {
      grid.innerHTML = h.items.map(roomCard).join('');
      $$('.room-card', grid).forEach((card) => {
        const enter = () => { location.hash = '#/room/' + card.dataset.id; };
        card.addEventListener('click', enter);
        card.addEventListener('keydown', (e) => {
          if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); enter(); }
        });
      });
      $$('.cover-img', grid).forEach((img) => img.addEventListener('error', () => img.remove()));
    }
    const more = $('#load-more');
    if (more) {
      more.innerHTML = h.page < h.pages ? '<button class="btn" id="more-btn">加载更多</button>' : '';
      const btn = $('#more-btn');
      if (btn) btn.addEventListener('click', () => loadRooms(false));
    }
  }

  function roomCard(r) {
    return `<article class="room-card" data-id="${r.id}" role="button" tabindex="0" aria-label="进入直播间：${esc(r.title)}">
      <div class="room-cover" style="${coverStyle(r.id)}">
        ${r.coverUrl ? `<img class="cover-img" src="${esc(r.coverUrl)}" alt="" loading="lazy">` : ''}
        <div class="cover-top">
          ${statusBadge(r.status)}
          <span class="badge">${ICON.eye}${fmt(r.status === 'LIVE' ? r.onlineCount : 0)}</span>
        </div>
        <span class="cover-initial">${esc(initial(r.title))}</span>
      </div>
      <div class="room-body">
        <h3>${esc(r.title)}</h3>
        <div class="sub">${esc(r.streamerName || '未知主播')} · ${esc(r.category || '其他')}</div>
        <div class="room-meta"><span>${fmt(r.viewCount)} 观看</span><span>${fmt(r.likeCount)} 点赞</span></div>
      </div>
    </article>`;
  }

  /* ------------------------------ room ------------------------------ */

  async function renderRoom(id) {
    if (!id) { location.hash = '#/'; return; }
    clearChatTimers();
    const view = $('#view');
    view.innerHTML = '<div class="spinner"></div>';
    let room;
    let liveCfg = null;
    try {
      const results = await Promise.all([
        api('/api/rooms/' + id),
        api(`/api/rooms/${id}/danmaku-config`).catch(() => null)
      ]);
      room = results[0];
      liveCfg = results[1];
    } catch (err) {
      showViewError(err, () => renderRoom(id));
      return;
    }
    state.chatTtlSeconds = chatTtlFrom(liveCfg);
    state.room = room;
    // 房间页不默认高亮首页：自己的直播间高亮主播中心，其他房间不高亮
    updateNav(state.user && room.streamerId === state.user.id ? 'studio' : '');
    state.chatColor = '#FFFFFF';
    const isLive = room.status === 'LIVE';
    view.innerHTML = `
      <div class="room-layout">
        <section class="stage-wrap">
          <div class="stage" id="stage">
            <div class="danmaku-layer" id="danmaku-layer"></div>
            ${isLive ? '<video id="live-video" controls autoplay muted playsinline></video>' :
              `<div class="stage-placeholder"><div><h3>${statusText(room.status)}</h3><p>${room.status === 'CLOSED' ? '本场直播已结束，可以看看其他直播间。' : '主播还没有开播，稍后再来看看吧。'}</p></div></div>`}
            <div class="stage-tools">
              ${isLive ? '<button class="btn btn-sm" id="sound-btn">开启声音</button>' : ''}
              ${state.user && room.streamerId === state.user.id
                ? (isLive
                  ? '<button class="btn btn-sm btn-danger" id="stop-live-btn">结束直播</button>'
                  : '<button class="btn btn-sm btn-primary" id="start-live-btn">开始直播</button>')
                : ''}
              <button class="btn btn-sm" id="share-btn">分享</button>
            </div>
          </div>
          <div class="panel panel-pad">
            <div class="room-title-row">
              <div>
                <h1>${esc(room.title)}</h1>
                <div class="sub">${esc(room.streamerName || '未知主播')} · ${esc(room.category || '其他')} · 房间号 ${esc(room.roomNo || room.id)}</div>
              </div>
              <button class="like-btn" id="like-btn">${ICON.heart} <span id="like-count">${fmt(room.likeCount)}</span><span class="like-heart-layer" id="like-heart-layer"></span></button>
            </div>
            <p class="muted" style="margin:12px 0 0">${esc(room.description || '主播很懒，还没有写简介。')}</p>
            <div class="stat-row">
              <span class="stat-pill">${ICON.eye} 在线 <b id="online-count">${fmt(room.status === 'LIVE' ? room.onlineCount : 0)}</b></span>
              <span class="stat-pill">观看 <b>${fmt(room.viewCount)}</b></span>
              <span class="stat-pill">状态 <b id="status-text">${statusText(room.status)}</b></span>
            </div>
          </div>
        </section>
        <aside class="side-panel">
          <div class="panel">
            <div class="panel-head"><h3>实时弹幕</h3><span class="muted" id="ws-status">连接中…</span></div>
            <div class="chat-list" id="chat-list"></div>
            <form class="chat-form" id="chat-form">
              <div class="chat-input-row"><input class="input" id="chat-input" maxlength="200" placeholder="说点什么…" autocomplete="off"></div>
              <div class="chat-options">
                <button type="button" class="color-dot active" data-color="#FFFFFF" style="background:#FFFFFF" title="白色"></button>
                <button type="button" class="color-dot" data-color="#ff4d8d" style="background:#ff4d8d" title="粉色"></button>
                <button type="button" class="color-dot" data-color="#22d3ee" style="background:#22d3ee" title="青色"></button>
                <button type="button" class="color-dot" data-color="#fbbf24" style="background:#fbbf24" title="黄色"></button>
                <button class="btn btn-primary btn-sm" type="submit" style="margin-left:auto">发送</button>
              </div>
            </form>
          </div>
          <div class="panel panel-pad">
            <h3 style="margin:0 0 8px;font-size:14px">直播信息</h3>
            <div class="muted" style="font-size:12px;display:flex;flex-direction:column;gap:6px">
              <span>开播时间：${dateText(room.startTime)}</span>
              <span>结束时间：${dateText(room.endTime)}</span>
            </div>
          </div>
        </aside>
      </div>`;

    const hint = isLive ? '还没有弹幕，来抢个沙发吧'
      : (room.status === 'CLOSED' ? '本场直播已结束，弹幕已关闭' : '主播未开播，弹幕暂未开放');
    const chatList = $('#chat-list');
    if (chatList) chatList.innerHTML = `<div class="chat-empty">${hint}</div>`;
    bindRoomEvents(room);
    setupPlayer(room);
    if (!isLive) {
      disableChat(room.status === 'CLOSED' ? '本场直播已结束' : '主播未开播');
      setWsStatus(statusText(room.status));
    }
    connectRoomWs(room);
  }

  function disableChat(hint) {
    const input = $('#chat-input');
    if (input) {
      input.disabled = true;
      input.placeholder = hint || '当前不可发送弹幕';
    }
    const sendBtn = $('#chat-form button[type=submit]');
    if (sendBtn) sendBtn.disabled = true;
    $$('.color-dot').forEach((dot) => { dot.disabled = true; });
  }

  function bindRoomEvents(room) {
    $('#like-btn').addEventListener('click', likeRoom);
    const soundBtn = $('#sound-btn');
    const syncSoundBtn = () => {
      const video = $('#live-video');
      if (!video || !soundBtn) return;
      soundBtn.textContent = (video.muted || video.volume === 0) ? '开启声音' : '关闭声音';
    };
    if (soundBtn) {
      soundBtn.addEventListener('click', () => {
        const video = $('#live-video');
        if (!video) return;
        if (video.muted || video.volume === 0) {
          video.muted = false;
          if (video.volume === 0) video.volume = 1;
          toast('已开启声音', 'success');
        } else {
          video.muted = true;
          toast('已关闭声音', 'info');
        }
        syncSoundBtn();
      });
    }
    const startLiveBtn = $('#start-live-btn');
    if (startLiveBtn) {
      startLiveBtn.addEventListener('click', () => openWhipModal(room.id, true));
    }
    const stopLiveBtn = $('#stop-live-btn');
    if (stopLiveBtn) {
      stopLiveBtn.addEventListener('click', async () => {
        stopLiveBtn.disabled = true;
        await stopWhip(room.id, true);
        await api(`/api/rooms/${room.id}/close`, { method: 'POST' }).catch(() => {});
        toast('已结束直播', 'success');
        renderRoom(room.id);
      });
    }
    const liveVideo = $('#live-video');
    if (liveVideo) {
      liveVideo.addEventListener('volumechange', syncSoundBtn);
      liveVideo.addEventListener('click', () => {
        if (liveVideo.muted) {
          liveVideo.muted = false;
          if (liveVideo.volume === 0) liveVideo.volume = 1;
          syncSoundBtn();
        }
      });
    }
    $('#share-btn').addEventListener('click', async () => {
      const url = location.href;
      try {
        if (!navigator.clipboard || !window.isSecureContext) throw new Error('clipboard unavailable');
        await navigator.clipboard.writeText(url);
        toast('直播间链接已复制', 'success');
      } catch (e) {
        const ta = document.createElement('textarea');
        ta.value = url;
        ta.style.cssText = 'position:fixed;top:-100px;left:0;opacity:0';
        document.body.appendChild(ta);
        ta.select();
        let ok = false;
        try { ok = document.execCommand('copy'); } catch (e2) { /* ignore */ }
        ta.remove();
        if (ok) toast('直播间链接已复制', 'success');
        else toast('复制失败，请手动复制：' + url, 'error');
      }
    });
    $('#chat-form').addEventListener('submit', sendDanmaku);
    $$('.color-dot').forEach((dot) => {
      dot.addEventListener('click', () => {
        $$('.color-dot').forEach((d) => d.classList.remove('active'));
        dot.classList.add('active');
        state.chatColor = dot.dataset.color;
      });
    });
  }

  function setupPlayer(room) {
    if (room.status !== 'LIVE') return;
    const video = $('#live-video');
    if (!video) return;
    let hls = null;
    let whepPc = null;
    let whepTried = false;
    let attempts = 0;
    const MAX_ATTEMPTS = 4;
    const active = () => video.isConnected && state.room && state.room.id === room.id && state.room.status === 'LIVE';

    const clearHls = () => {
      if (!hls) return;
      try { hls.destroy(); } catch (e) { /* ignore */ }
      hls = null;
    };
    const closeWhep = () => {
      if (whepPc) {
        try { whepPc.close(); } catch (e) { /* ignore */ }
        whepPc = null;
      }
      video.srcObject = null;
    };

    // 刚开播时媒体服务器可能还没准备好，失败后自动重试几次再提示
    const retryLater = (msg) => {
      if (!active()) return;
      if (attempts >= MAX_ATTEMPTS) {
        showPlayerHint('暂时无法播放，主播可能未开播，请刷新重试');
        return;
      }
      attempts += 1;
      showPlayerHint(`${msg || '等待直播画面'}，正在重试（${attempts}/${MAX_ATTEMPTS}）…`);
      setTimeout(() => {
        if (!active()) return;
        whepTried = false;
        if (room.playUrlWhep) tryWhep();
        else if (!startHls()) retryLater('暂未获取到播放地址');
      }, 2000);
    };

    const startHls = () => {
      clearHls();
      if (room.playUrlHls && window.Hls && window.Hls.isSupported()) {
        try {
          hls = new window.Hls({ lowLatencyMode: true });
          hls.loadSource(room.playUrlHls);
          hls.attachMedia(video);
          hls.on(window.Hls.Events.ERROR, (_, data) => {
            if (!data || !data.fatal) return;
            clearHls();
            retryLater('HLS 播放中断');
          });
          return true;
        } catch (e) { /* fall through */ }
      }
      if (room.playUrlHls) {
        video.src = room.playUrlHls;
        return true;
      }
      return false;
    };

    // 优先 WebRTC/WHEP：延迟最低；若 8 秒内没有画面（如 UDP 受限），自动回退 HLS
    const tryWhep = async () => {
      if (whepTried || !room.playUrlWhep) return;
      whepTried = true;
      try {
        clearHls();
        showPlayerHint('正在连接 WebRTC 直播…');
        whepPc = await startWhep(room.playUrlWhep, video);
        let fellBack = false;
        const toHls = (msg) => {
          if (fellBack) return;
          fellBack = true;
          closeWhep();
          showPlayerHint(msg);
          if (!startHls()) retryLater('暂未获取到播放地址');
        };
        whepPc.addEventListener('iceconnectionstatechange', () => {
          if (whepPc && whepPc.iceConnectionState === 'failed') toHls('WebRTC 连接失败，已切换 HLS 播放');
        });
        whepPc.addEventListener('connectionstatechange', () => {
          if (whepPc && whepPc.connectionState === 'failed') toHls('WebRTC 连接失败，已切换 HLS 播放');
        });
        const onPlaying = () => {
          if (!whepPc) return;
          if (video.readyState >= 2 && video.videoWidth > 0) {
            attempts = 0;
            showPlayerHint('WebRTC 低延迟播放中，可点「开启声音」听主播说话');
          }
        };
        video.addEventListener('playing', onPlaying, { once: true });
        video.addEventListener('loadeddata', onPlaying, { once: true });
        setTimeout(() => {
          if (!active()) return;
          if (fellBack || !whepPc || (video.readyState >= 2 && video.videoWidth > 0)) return;
          toHls('WebRTC 画面加载超时，已切换 HLS 播放');
        }, 8000);
      } catch (e) {
        closeWhep();
        showPlayerHint('WebRTC 暂不可用，已切换 HLS 播放');
        if (!startHls()) retryLater('WebRTC 播放失败');
      }
    };

    video.addEventListener('playing', () => {
      attempts = 0;
      if (hls) showPlayerHint('已通过 HLS 播放，延迟会略高于 WebRTC');
    }, { once: true });
    if (room.playUrlWhep) tryWhep();
    else if (!startHls()) retryLater('暂未获取到播放地址');
  }

  function showPlayerHint(text) {
    const stage = $('#stage');
    if (!stage) return;
    let hint = $('#player-hint');
    if (!hint) {
      hint = document.createElement('div');
      hint.id = 'player-hint';
      hint.style.cssText = 'position:absolute;left:14px;top:14px;z-index:5;padding:8px 12px;border-radius:10px;background:rgba(6,8,16,.72);border:1px solid rgba(255,255,255,.14);font-size:12px;color:#c9d0e3;backdrop-filter:blur(8px)';
      stage.appendChild(hint);
    }
    hint.textContent = text;
  }

  function chatTtlFrom(cfg) {
    const n = Number(cfg && cfg.realtimeTtlSeconds);
    return Number.isFinite(n) && n > 0 ? n : 5;
  }

  function clearChatTimers() {
    const list = $('#chat-list');
    if (!list) return;
    $$('.chat-item', list).forEach((el) => {
      if (el._ttlTimer) {
        clearTimeout(el._ttlTimer);
        el._ttlTimer = null;
      }
    });
  }

  function appendChat(d, pending) {
    const list = $('#chat-list');
    if (!list) return;
    const empty = $('.chat-empty', list);
    if (empty) empty.remove();
    const item = document.createElement('div');
    item.className = 'chat-item' + (pending ? ' pending' : '') + (d.folded ? ' folded' : '');
    const who = document.createElement('div');
    who.className = 'who';
    who.textContent = d.nickname || '观众';
    if (d.folded) {
      const tag = document.createElement('span');
      tag.className = 'fold-tag';
      tag.textContent = '已折叠';
      who.appendChild(tag);
    }
    const msg = document.createElement('div');
    msg.className = 'msg';
    msg.textContent = d.content || '';
    if (d.color) msg.style.color = d.color;
    item.appendChild(who);
    item.appendChild(msg);
    list.appendChild(item);
    // 实时弹幕只保留指定时长，到期立即从列表移除，避免长期堆积占用内存
    item._ttlTimer = setTimeout(() => {
      item._ttlTimer = null;
      if (item.parentNode) item.parentNode.removeChild(item);
    }, state.chatTtlSeconds * 1000);
    while (list.children.length > 200) {
      const first = list.firstElementChild;
      if (first._ttlTimer) clearTimeout(first._ttlTimer);
      list.removeChild(first);
    }
    list.scrollTop = list.scrollHeight;
  }

  function spawnDanmaku(text, color) {
    const layer = $('#danmaku-layer');
    if (!layer) return;
    while (layer.children.length > 40) layer.removeChild(layer.firstElementChild);
    const el = document.createElement('span');
    el.className = 'danmaku-item';
    el.textContent = text;
    el.style.color = color || '#FFFFFF';
    el.style.top = (8 + Math.random() * 70) + '%';
    const duration = 8 + Math.random() * 4;
    el.style.animationDuration = duration + 's';
    layer.appendChild(el);
    el.addEventListener('animationend', () => el.remove());
  }

  async function sendDanmaku(e) {
    e.preventDefault();
    if (state.room && state.room.status !== 'LIVE') {
      toast('直播未开始或已结束，暂不能发送弹幕', 'info');
      return;
    }
    if (!state.user) { openAuth('login'); return; }
    const input = $('#chat-input');
    const content = input.value.trim();
    if (!content) return;
    const payload = { content, color: state.chatColor, fontSize: 18, mode: 1 };
    if (state.ws && state.ws.readyState === WebSocket.OPEN) {
      state.ws.send(JSON.stringify({ type: 'DANMAKU', roomId: state.room.id, data: payload }));
      input.value = '';
    } else {
      try {
        await api(`/api/rooms/${state.room.id}/danmaku`, { method: 'POST', body: payload });
        input.value = '';
        appendChat({ nickname: state.user.nickname || state.user.username, content, color: state.chatColor }, false);
      } catch (err) {
        toast(err.message, 'error');
      }
    }
  }

  function likeRoom() {
    if (!state.user) { openAuth('login'); return; }
    if (!state.room || state.room.status !== 'LIVE') {
      toast('直播未开始或已结束，暂不能点赞', 'info');
      return;
    }
    const roomId = state.room.id;
    // 切换房间时先把上一个房间的点赞批量提交，避免计数串房间
    if (state.likeQueueRoomId && state.likeQueueRoomId !== roomId) {
      flushLikes(state.likeQueueRoomId);
      if (state.likeTimer) {
        clearTimeout(state.likeTimer);
        state.likeTimer = null;
      }
    }
    state.likeQueueRoomId = roomId;
    state.likeQueueAmount += 1;
    state.room.likeCount = Number(state.room.likeCount || 0) + 1;
    const a = $('#like-count');
    if (a) a.textContent = fmt(state.room.likeCount);
    spawnLikeHeart();
    // 300ms 内的连续点击合并成一次请求，数字仍逐次 +1
    if (!state.likeTimer) {
      state.likeTimer = setTimeout(() => {
        state.likeTimer = null;
        flushLikes(state.likeQueueRoomId);
      }, 300);
    }
  }

  async function flushLikes(roomId) {
    const amount = state.likeQueueAmount;
    state.likeQueueAmount = 0;
    state.likeQueueRoomId = null;
    if (!roomId || amount <= 0) return;
    try {
      const data = await api(`/api/rooms/${roomId}/like`, { method: 'POST', body: { amount } });
      if (data && data.likeCount !== undefined && state.room && state.room.id === roomId && state.likeQueueAmount === 0) {
        state.room.likeCount = data.likeCount;
        const a = $('#like-count');
        if (a) a.textContent = fmt(data.likeCount);
      }
    } catch (err) {
      // 失败时以服务端计数为准，避免本地数字虚高
      try {
        const info = await api(`/api/rooms/${roomId}/like-count`, { auth: false });
        if (info && info.likeCount !== undefined && state.room && state.room.id === roomId) {
          state.room.likeCount = info.likeCount;
          const a = $('#like-count');
          if (a) a.textContent = fmt(info.likeCount);
        }
      } catch (e) { /* ignore */ }
      if (err.code !== 42901) toast(err.message, 'error');
    }
  }

  function spawnLikeHeart() {
    const layer = $('#like-heart-layer');
    if (!layer) return;
    // 控制同时存在的动画节点数量，避免快速点击堆积 DOM
    while (layer.childElementCount >= 20) {
      layer.firstElementChild.remove();
    }
    const el = document.createElement('span');
    el.className = 'like-heart';
    el.textContent = '❤';
    el.style.left = (35 + Math.random() * 30) + '%';
    el.style.setProperty('--drift', (Math.random() * 36 - 18).toFixed(0) + 'px');
    layer.appendChild(el);
    const remove = () => el.remove();
    const timer = setTimeout(remove, 1500);
    el.addEventListener('animationend', () => {
      clearTimeout(timer);
      remove();
    }, { once: true });
  }

  function connectRoomWs(room) {
    closeRoomWs();
    state.wsManualClose = false;
    state.wsRoomId = room.id;
    const base = new URL(cfg.apiBase);
    const proto = base.protocol === 'https:' ? 'wss' : 'ws';
    const token = state.token ? `&token=${encodeURIComponent(state.token)}` : '';
    const url = `${proto}://${base.host}/ws/danmaku?roomId=${room.id}${token}`;
    let ws;
    try {
      ws = new WebSocket(url);
    } catch (e) {
      toast('无法建立 WebSocket 连接', 'error');
      return;
    }
    state.ws = ws;
    setWsStatus('连接中…');
    ws.addEventListener('open', () => {
      setWsStatus(state.room && state.room.status === 'LIVE' ? '已连接' : statusText(state.room && state.room.status));
      clearInterval(state.pingTimer);
      state.pingTimer = setInterval(() => {
        if (ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify({ type: 'PING' }));
      }, 25000);
    });
    ws.addEventListener('message', (event) => {
      let msg;
      try { msg = JSON.parse(event.data); } catch (e) { return; }
      const data = msg.data || {};
      switch (msg.type) {
        case 'CONNECTED':
          if (data.onlineCount !== undefined) updateOnline(data.onlineCount);
          if (data.config) state.chatTtlSeconds = chatTtlFrom(data.config);
          break;
        case 'CONFIG_CHANGED':
          if (data.realtimeTtlSeconds !== undefined) {
            state.chatTtlSeconds = chatTtlFrom(data);
          }
          break;
        case 'ONLINE':
          updateOnline(data.onlineCount);
          break;
        case 'DANMAKU':
          appendChat(data, false);
          if (!data.folded) spawnDanmaku(data.content, data.color);
          break;
        case 'LIKE':
          if (data.likeCount !== undefined && state.likeQueueAmount === 0) {
            state.room.likeCount = data.likeCount;
            const a = $('#like-count');
            if (a) a.textContent = fmt(data.likeCount);
          }
          break;
        case 'ROOM_STATUS':
          if (data.status) {
            const prevStatus = state.room ? state.room.status : null;
            if (state.room) state.room.status = data.status;
            const st = $('#status-text');
            if (st) st.textContent = statusText(data.status);
            if (data.status === 'LIVE' && prevStatus !== 'LIVE' && state.room) {
              toast('主播开播了', 'success');
              renderRoom(state.room.id);
              return;
            }
            if (data.status !== 'LIVE') {
              toast(data.status === 'CLOSED' ? '直播已结束' : '主播已下播', 'info');
              setWsStatus(statusText(data.status));
              updateOnline(0);
              disableChat(data.status === 'CLOSED' ? '本场直播已结束' : '主播已下播');
              const video = $('#live-video');
              if (video) {
                try { video.pause(); video.srcObject = null; } catch (e) { /* ignore */ }
              }
              const stage = $('#stage');
              if (stage && !$('.stage-placeholder', stage)) {
                const ph = document.createElement('div');
                ph.className = 'stage-placeholder';
                ph.innerHTML = `<div><h3>${statusText(data.status)}</h3><p>本场直播已结束，可以看看其他直播间。</p></div>`;
                stage.appendChild(ph);
              }
              const playerHint = $('#player-hint');
              if (playerHint) playerHint.remove();
            }
          }
          break;
        case 'ERROR':
          toast(data.message || '操作失败', 'error');
          if (data.code === 40101) openAuth('login');
          break;
        case 'OVERLOAD':
          toast(data.message || '弹幕太火爆了，请稍后再试', 'error');
          break;
        case 'DANMAKU_RESULT':
          if (data.status === 'PENDING') toast('弹幕已提交审核', 'info');
          else if (data.status === 'REJECTED') toast('弹幕未通过审核', 'error');
          break;
        case 'SYSTEM':
          if (data.message) toast(data.message, 'info');
          break;
        default:
          break;
      }
    });
    ws.addEventListener('close', () => {
      setWsStatus('已断开');
      clearInterval(state.pingTimer);
      if (!state.wsManualClose && state.wsRoomId === room.id) {
        setTimeout(() => {
          if (state.wsRoomId === room.id && !state.wsManualClose) connectRoomWs(room);
        }, 3000);
      }
    });
    ws.addEventListener('error', () => setWsStatus('连接异常'));
  }

  function setWsStatus(text) {
    const el = $('#ws-status');
    if (el) el.textContent = text;
  }

  function updateOnline(count) {
    if (state.room) state.room.onlineCount = count;
    const el = $('#online-count');
    if (!el) return;
    // 非直播状态下不展示房间内挂机人数，避免“未开播却在线 1”的误导
    el.textContent = fmt(state.room && state.room.status === 'LIVE' ? count : 0);
  }

  function closeRoomWs() {
    state.wsManualClose = true;
    state.wsRoomId = null;
    clearInterval(state.pingTimer);
    state.pingTimer = null;
    if (state.ws) {
      try { state.ws.close(); } catch (e) { /* ignore */ }
      state.ws = null;
    }
  }

  async function startWhep(url, video) {
    if (!url) throw new Error('WHEP 地址为空');
    const pc = new RTCPeerConnection();
    video.srcObject = new MediaStream();
    try {
      pc.ontrack = (event) => {
        event.streams[0].getTracks().forEach((track) => {
          if (video.srcObject) video.srcObject.addTrack(track);
        });
        video.play().catch(() => {});
      };
      pc.addTransceiver('video', { direction: 'recvonly' });
      pc.addTransceiver('audio', { direction: 'recvonly' });
      const offer = await pc.createOffer();
      await pc.setLocalDescription(offer);
      await waitIce(pc);
      const ctrl = new AbortController();
      const abortTimer = setTimeout(() => ctrl.abort(), 6000);
      let res;
      try {
        res = await fetch(url, {
          method: 'POST',
          headers: { 'Content-Type': 'application/sdp' },
          body: pc.localDescription.sdp,
          signal: ctrl.signal
        });
      } finally {
        clearTimeout(abortTimer);
      }
      if (!res.ok) throw new Error('WHEP ' + res.status);
      const answer = await res.text();
      await pc.setRemoteDescription({ type: 'answer', sdp: answer });
      return pc;
    } catch (err) {
      // 失败时必须清掉空 MediaStream，否则会阻塞后续 HLS 播放
      try { pc.close(); } catch (e) { /* ignore */ }
      try { video.srcObject = null; } catch (e) { /* ignore */ }
      throw err;
    }
  }

  function waitIce(pc, timeout = 3000) {
    if (pc.iceGatheringState === 'complete') return Promise.resolve();
    return new Promise((resolve) => {
      const timer = setTimeout(resolve, timeout);
      const check = () => {
        if (pc.iceGatheringState === 'complete') {
          clearTimeout(timer);
          pc.removeEventListener('icegatheringstatechange', check);
          resolve();
        }
      };
      pc.addEventListener('icegatheringstatechange', check);
    });
  }

  /* ------------------------------ studio ------------------------------ */

  async function renderStudio() {
    const view = $('#view');
    if (!state.user) {
      view.innerHTML = `<div class="empty"><strong>请先登录</strong><p>登录后即可创建自己的直播间并开播。</p><div style="display:flex;gap:10px;justify-content:center;margin-top:16px"><button class="btn btn-primary" id="go-login">去登录</button></div></div>`;
      $('#go-login').addEventListener('click', () => openAuth('login'));
      return;
    }
    const isStreamer = state.user.role === 'STREAMER' || state.user.role === 'ADMIN';
    view.innerHTML = `
      <div class="section-head" style="margin-top:0">
        <div><h2>主播中心</h2><p>创建直播间，打开摄像头即可开播。</p></div>
        <span class="stat-pill">当前身份 <b>${roleText(state.user.role)}</b></span>
      </div>
      <div class="two-col">
        <div class="panel panel-pad">
          <h3 style="margin:0 0 14px;font-size:16px">创建直播间</h3>
          ${isStreamer ? '' : '<div class="error-box" style="margin:0 0 14px">当前账号是观众，无法创建直播间。请联系管理员调整为 STREAMER。</div>'}
          <form id="create-room-form">
            <div class="field"><label>房间标题</label><input class="input" name="title" maxlength="128" placeholder="例如：今晚一起看比赛" required ${isStreamer ? '' : 'disabled'}></div>
            <div class="form-grid">
              <div class="field"><label>分类</label><input class="input" name="category" maxlength="32" placeholder="游戏 / 音乐 / 聊天" ${isStreamer ? '' : 'disabled'}></div>
              <div class="field"><label>封面地址（可选）</label><input class="input" name="coverUrl" maxlength="255" placeholder="https://..." ${isStreamer ? '' : 'disabled'}></div>
            </div>
            <div class="field"><label>简介</label><textarea class="textarea" name="description" maxlength="500" placeholder="简单介绍一下本场直播" ${isStreamer ? '' : 'disabled'}></textarea></div>
            <button class="btn btn-primary btn-block" type="submit" ${isStreamer ? '' : 'disabled'}>创建直播间</button>
          </form>
        </div>
        <div class="panel panel-pad">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:14px">
            <h3 style="margin:0;font-size:16px">我的直播间</h3>
            <button class="btn btn-sm" id="refresh-rooms">刷新</button>
          </div>
          <div id="my-rooms"><div class="spinner"></div></div>
        </div>
      </div>`;

    if (isStreamer) {
      $('#create-room-form').addEventListener('submit', async (e) => {
        e.preventDefault();
        const form = e.currentTarget;
        const btn = $('button[type=submit]', form);
        btn.disabled = true;
        btn.textContent = '创建中…';
        try {
          const room = await api('/api/rooms', {
            method: 'POST',
            body: {
              title: form.title.value.trim(),
              category: form.category.value.trim() || '其他',
              coverUrl: form.coverUrl.value.trim() || undefined,
              description: form.description.value.trim() || undefined
            }
          });
          toast('直播间创建成功', 'success');
          form.reset();
          await loadMyRooms();
          if (room && room.id) location.hash = '#/room/' + room.id;
        } catch (err) {
          toast(err.message, 'error');
        } finally {
          btn.disabled = false;
          btn.textContent = '创建直播间';
        }
      });
    }
    $('#refresh-rooms').addEventListener('click', loadMyRooms);
    await loadMyRooms();
  }

  async function loadMyRooms() {
    const box = $('#my-rooms');
    if (!box) return;
    try {
      const rooms = await api('/api/rooms/my');
      if (!rooms || !rooms.length) {
        box.innerHTML = '<div class="empty" style="padding:28px 16px"><strong>还没有直播间</strong><p>在左侧创建一个，马上开始。</p></div>';
        return;
      }
      box.innerHTML = `<div class="room-list">${rooms.map((r) => `
        <div class="room-row">
          <div class="room-thumb" style="${coverStyle(r.id)}">${esc(initial(r.title))}</div>
          <div class="room-row-main"><h4>${esc(r.title)}</h4><p>${statusText(r.status)} · ${fmt(r.status === 'LIVE' ? r.onlineCount : 0)} 在线 · 房间号 ${esc(r.roomNo || r.id)}</p></div>
          <div class="room-row-actions">
            <button class="btn btn-sm" data-enter="${r.id}">进入</button>
            ${r.status === 'LIVE'
              ? `<button class="btn btn-sm btn-danger" data-close-room="${r.id}">关播</button>`
              : `<button class="btn btn-sm" data-open-room="${r.id}">开播</button>`}
          </div>
        </div>`).join('')}</div>`;
      $$('[data-enter]', box).forEach((b) => b.addEventListener('click', () => { location.hash = '#/room/' + b.dataset.enter; }));
      $$('[data-open-room]', box).forEach((b) => b.addEventListener('click', () => openWhipModal(Number(b.dataset.openRoom), true)));
      $$('[data-close-room]', box).forEach((b) => b.addEventListener('click', async () => {
        try { await api(`/api/rooms/${b.dataset.closeRoom}/close`, { method: 'POST' }); toast('已关播', 'success'); await loadMyRooms(); }
        catch (err) { toast(err.message, 'error'); }
      }));
    } catch (err) {
      box.innerHTML = `<div class="error-box">${esc(err.message)}</div>`;
    }
  }

  async function openWhipModal(roomId, autoStart = false) {
    let cred = null;
    let error = null;
    try {
      cred = await api(`/api/rooms/${roomId}/whip`);
    } catch (err) {
      error = err;
    }
    const body = error
      ? `<div class="error-box" style="margin:0">${esc(error.message)}</div>
         <p class="hint" style="margin-top:12px">请确认后端已启用 WebRTC 推流（SRS_WEBRTC_ENABLED）并已启动媒体服务器。</p>`
      : `<div class="field"><label>WHIP 推流地址</label><input class="input" id="whip-url" readonly value="${esc(cred.whipUrl)}"></div>
         <div class="hint">有效期 ${Math.round((cred.expiresIn || 3600) / 60)} 分钟。点击下方按钮后会请求摄像头权限，并通过 WebRTC 推流到媒体服务器。</div>
         <div class="grid" style="display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:12px">
           <span class="stat-pill">app <b>${esc(cred.app)}</b></span>
           <span class="stat-pill">stream <b>${esc(cred.stream)}</b></span>
         </div>
         <div id="whip-status" class="hint" style="margin-top:12px"></div>
         <video id="whip-preview" autoplay muted playsinline style="width:100%;margin-top:12px;border-radius:12px;background:#000;aspect-ratio:16/9;display:none"></video>`;
    const actions = error
      ? '<button class="btn" data-close>关闭</button>'
      : '<button class="btn" data-close>关闭</button><button class="btn btn-primary" id="whip-start">打开摄像头并推流</button><button class="btn btn-danger" id="whip-stop" style="display:none">停止推流</button>';
    let keepStreamOnClose = false;
    const modal = showModal(modalShell('摄像头推流 · WHIP', body, actions), {
      wide: true,
      onClose: () => { if (!keepStreamOnClose) stopWhip(roomId, true); }
    });
    if (error) return;

    const startCapture = async () => {
      const btn = $('#whip-start');
      const status = $('#whip-status');
      const video = $('#whip-preview');
      btn.disabled = true;
      status.textContent = '正在请求摄像头并建立 WebRTC 连接…';
      try {
        const result = await startWhip(cred.whipUrl, video);
        state.whip = { ...result, roomId };
        video.style.display = 'block';
        $('#whip-stop').style.display = 'inline-flex';
        btn.style.display = 'none';
        status.textContent = '推流已建立，正在进入直播间…';
        await api(`/api/rooms/${roomId}/open`, { method: 'POST' });
        toast('开播成功，已开始推流', 'success');
        // 推流保持，关闭弹窗并进入自己的直播间，方便看观众弹幕
        keepStreamOnClose = true;
        modal.close();
        if (location.hash === '#/room/' + roomId) await renderRoom(roomId);
        else location.hash = '#/room/' + roomId;
      } catch (err) {
        const denied = err && (err.name === 'NotAllowedError' || /permission|denied/i.test(err.message || ''));
        const reason = denied ? '未获得摄像头/麦克风权限，请在浏览器地址栏允许后重试' : (err.message || '未知错误');
        btn.disabled = false;
        status.textContent = '推流失败：' + reason;
        toast('推流失败：' + reason, 'error');
        stopWhip(roomId, false);
      }
    };

    $('#whip-start').addEventListener('click', startCapture);
    $('#whip-stop').addEventListener('click', async () => {
      await stopWhip(roomId, true);
      await api(`/api/rooms/${roomId}/close`, { method: 'POST' }).catch(() => {});
      modal.close();
      toast('已停止推流', 'success');
      await loadMyRooms();
    });

    // 从「开播」按钮进入时，直接请求摄像头并开始推流
    if (autoStart) startCapture();
  }

  // HLS 转封装只支持 H.264；这里只保留 H.264，避免媒体服务器协商成 VP8 导致 HLS 无法生成
  function preferH264(pc) {
    if (typeof RTCRtpSender === 'undefined' || !RTCRtpSender.getCapabilities) return;
    const caps = RTCRtpSender.getCapabilities('video');
    if (!caps || !caps.codecs || !caps.codecs.length) return;
    const h264 = caps.codecs.filter((c) => /video\/h264/i.test(c.mimeType));
    if (!h264.length) return;
    pc.getTransceivers().forEach((t) => {
      if (t.sender && t.sender.track && t.sender.track.kind === 'video'
        && typeof t.setCodecPreferences === 'function') {
        try { t.setCodecPreferences(h264); } catch (e) { /* ignore */ }
      }
    });
  }

  async function startWhip(whipUrl, video) {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      throw new Error('当前浏览器不支持摄像头采集，请使用 Chrome/Edge');
    }
    const stream = await navigator.mediaDevices.getUserMedia({
      video: { width: { ideal: 1280 }, height: { ideal: 720 } },
      audio: true
    });
    const pc = new RTCPeerConnection();
    try {
      stream.getTracks().forEach((track) => pc.addTrack(track, stream));
      preferH264(pc);
      video.srcObject = stream;
      const offer = await pc.createOffer();
      await pc.setLocalDescription(offer);
      await waitIce(pc);
      const res = await fetch(whipUrl, {
        method: 'POST',
        headers: { 'Content-Type': 'application/sdp' },
        body: pc.localDescription.sdp
      });
      if (!res.ok) {
        throw new Error(`推流服务返回 ${res.status}，请检查媒体服务器是否正常运行`);
      }
      const answer = await res.text();
      await pc.setRemoteDescription({ type: 'answer', sdp: answer });
      return { pc, stream };
    } catch (err) {
      // 失败时释放摄像头和连接，避免页面提示失败但摄像头仍被占用
      stream.getTracks().forEach((t) => { try { t.stop(); } catch (e) { /* ignore */ } });
      try { pc.close(); } catch (e) { /* ignore */ }
      if (video.srcObject === stream) video.srcObject = null;
      throw err;
    }
  }

  async function stopWhip(roomId, silent) {
    if (!state.whip) return;
    if (roomId != null && state.whip.roomId != null && state.whip.roomId !== roomId) return;
    try {
      state.whip.stream.getTracks().forEach((t) => t.stop());
      state.whip.pc.close();
    } catch (e) { /* ignore */ }
    state.whip = null;
    if (!silent) toast('已停止本地采集', 'info');
  }

  /* ------------------------------ admin ------------------------------ */

  async function renderAdmin() {
    const view = $('#view');
    if (!state.user) {
      view.innerHTML = `<div class="empty"><strong>请先登录</strong><p>管理后台仅管理员可访问。</p><div style="margin-top:16px"><button class="btn btn-primary" id="go-login">去登录</button></div></div>`;
      $('#go-login').addEventListener('click', () => openAuth('login'));
      return;
    }
    if (state.user.role !== 'ADMIN') {
      view.innerHTML = `<div class="empty"><strong>无权访问</strong><p>当前账号不是管理员。</p></div>`;
      return;
    }
    view.innerHTML = `
      <div class="section-head" style="margin-top:0"><div><h2>管理后台</h2><p>数据概览、弹幕审核、用户与直播间管理。</p></div></div>
      <div class="tabs" id="admin-tabs">
        <button class="tab active" data-tab="overview">数据概览</button>
        <button class="tab" data-tab="pending">待审弹幕</button>
        <button class="tab" data-tab="quality">治理策略</button>
        <button class="tab" data-tab="users">用户管理</button>
        <button class="tab" data-tab="rooms">直播间管理</button>
      </div>
      <div id="admin-content"><div class="spinner"></div></div>`;
    $$('#admin-tabs .tab').forEach((tab) => {
      tab.addEventListener('click', () => {
        $$('#admin-tabs .tab').forEach((t) => t.classList.remove('active'));
        tab.classList.add('active');
        loadAdminTab(tab.dataset.tab);
      });
    });
    loadAdminTab('overview');
  }

  async function loadAdminTab(tab) {
    const box = $('#admin-content');
    if (!box) return;
    box.innerHTML = '<div class="spinner"></div>';
    try {
      if (tab === 'overview') await adminOverview(box);
      else if (tab === 'pending') await adminPending(box);
      else if (tab === 'quality') await adminQuality(box);
      else if (tab === 'users') await adminUsers(box);
      else if (tab === 'rooms') await adminRooms(box);
    } catch (err) {
      box.innerHTML = `<div class="error-box">${esc(err.message)}</div>`;
    }
  }

  async function adminOverview(box) {
    const [overview, trend, governance] = await Promise.all([
      api('/api/admin/stats/overview'),
      api('/api/admin/stats/danmaku-trend?days=7').catch(() => []),
      api('/api/admin/stats/governance?days=7').catch(() => ({}))
    ]);
    const cards = [
      ['用户总数', overview.userCount],
      ['直播间', overview.roomCount],
      ['正在直播', overview.liveRoomCount],
      ['弹幕总数', overview.danmakuCount],
      ['点赞总数', overview.likeCount],
      ['实时在线', overview.onlineTotal],
      ['待审弹幕', overview.pendingCount]
    ];
    const max = Math.max(1, ...(trend || []).map((d) => Number(d.count || 0)));
    box.innerHTML = `
      <div class="stat-grid">${cards.map(([k, v]) => `<div class="stat-card"><span>${k}</span><b>${fmt(v)}</b></div>`).join('')}</div>
      <div class="panel panel-pad" style="margin-top:18px">
        <div class="section-head" style="margin:0 0 6px"><div><h2 style="font-size:16px">近 7 日弹幕趋势</h2><p>按自然日统计</p></div></div>
        <div class="bar-chart">${(trend || []).map((d) => {
          const h = Math.round((Number(d.count || 0) / max) * 120);
          return `<div class="bar-col"><div class="bar-track"><div class="bar-fill" style="height:${h}px"></div></div><span class="bar-label">${esc(String(d.date || '').slice(5))}</span></div>`;
        }).join('')}</div>
      </div>
      <div class="panel panel-pad" style="margin-top:18px">
        <h2 style="font-size:16px;margin:0 0 12px">治理效果（近 7 日）</h2>
        <div class="stat-row">
          <span class="stat-pill">决策总数 <b>${fmt(governance.total)}</b></span>
          <span class="stat-pill">放行 <b>${fmt(governance.passed)}</b></span>
          <span class="stat-pill">折叠 <b>${fmt(governance.folded)}</b></span>
          <span class="stat-pill">转人工 <b>${fmt(governance.review)}</b></span>
          <span class="stat-pill">拦截 <b>${fmt(governance.blocked)}</b></span>
          <span class="stat-pill">拦截率 <b>${governance.blockRate != null ? governance.blockRate + '%' : '—'}</b></span>
          <span class="stat-pill">过载 <b>${fmt(governance.overloadCount)}</b></span>
        </div>
      </div>`;
  }

  async function adminPending(box) {
    const page = await api('/api/admin/danmaku?page=1&size=20&status=PENDING');
    const rows = page.records || [];
    box.innerHTML = `<div class="panel panel-pad"><div class="section-head" style="margin:0 0 12px"><div><h2 style="font-size:16px">待审弹幕</h2><p>共 ${fmt(page.total)} 条</p></div></div>
      ${rows.length ? `<div class="table-wrap"><table class="table"><thead><tr><th>用户</th><th>内容</th><th>质量分</th><th>时间</th><th>操作</th></tr></thead><tbody>
      ${rows.map((d) => `<tr><td>${esc(d.nickname || d.userId)}</td><td>${esc(d.content)}</td><td>${d.qualityScore != null ? d.qualityScore : '—'}</td><td>${dateText(d.sentAt)}</td>
        <td><div class="actions"><button class="btn btn-sm" data-approve="${d.id}">通过</button><button class="btn btn-sm btn-danger" data-reject="${d.id}">拒绝</button></div></td></tr>`).join('')}
      </tbody></table></div>` : '<div class="empty"><strong>没有待审弹幕</strong><p>治理引擎会把可疑内容放到这里。</p></div>'}</div>`;
    $$('[data-approve]', box).forEach((b) => b.addEventListener('click', async () => {
      try { await api(`/api/admin/danmaku/${b.dataset.approve}/approve`, { method: 'POST' }); toast('已通过', 'success'); loadAdminTab('pending'); }
      catch (err) { toast(err.message, 'error'); }
    }));
    $$('[data-reject]', box).forEach((b) => b.addEventListener('click', async () => {
      try { await api(`/api/admin/danmaku/${b.dataset.reject}/reject`, { method: 'POST', body: { reason: '内容不符合规范' } }); toast('已拒绝', 'success'); loadAdminTab('pending'); }
      catch (err) { toast(err.message, 'error'); }
    }));
  }

  async function adminQuality(box) {
    const [cfg, words, changeLog, aiStats] = await Promise.all([
      api('/api/admin/danmaku-config'),
      api('/api/admin/sensitive-words?page=1&size=20').catch(() => ({ records: [] })),
      api('/api/admin/audit-logs?page=1&size=5&action=CONFIG_UPDATE').catch(() => ({ records: [] })),
      api('/api/admin/ai/stats').catch(() => null)
    ]);
    const wordRows = words.records || [];
    const changeRows = changeLog.records || [];
    const ai = aiStats || {};
    const aiCards = [
      ['运行状态', ai.enabled ? '已启用' : '未启用'],
      ['模型', ai.model || '—'],
      ['审核前窗口', Number(cfg.aiWindowSeconds) > 0 ? `${Number(cfg.aiWindowSeconds)} 秒 / ${Number(cfg.aiWindowLimit)} 条` : '不限制'],
      ['今日调用', `${fmt(ai.todayCalls || 0)} / ${fmt(ai.dailyLimit || 0)}`],
      ['AI 拦截', fmt(ai.blocked || 0)],
      ['建议人工', fmt(ai.reviewed || 0)],
      ['调用失败', fmt(ai.errors || 0)],
      ['跳过/缓存', `${fmt(ai.skipped || 0)} / ${fmt(ai.cacheHits || 0)}`],
      ['平均延迟', `${fmt(ai.avgLatencyMs || 0)} ms`]
    ];
    const numVal = (v) => (v === null || v === undefined ? '' : Number(v));
    const levelText = { BLOCK: '拦截', REVIEW: '转人工', REPLACE: '替换' };
    box.innerHTML = `
      <div class="panel panel-pad" style="margin-bottom:18px">
        <div class="section-head" style="margin:0 0 14px"><div><h2 style="font-size:16px">AI 语义审核</h2><p>限流放行后调用云端小模型；超时、超限、失败自动降级为纯规则审核。</p></div>
          <span class="badge ${ai.enabled ? 'live' : 'offline'}">${ai.enabled ? '运行中' : '未启用'}</span></div>
        <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(140px,1fr));gap:12px">
          ${aiCards.map(([k, v]) => `<div><div class="hint">${k}</div><div style="font-weight:700;margin-top:2px">${v}</div></div>`).join('')}
        </div>
        ${ai.circuitOpen ? '<p class="hint" style="margin:12px 0 0;color:var(--amber)">AI 接口连续失败，当前处于熔断降级状态，弹幕走规则审核。</p>' : ''}
      </div>
      <div class="panel panel-pad">
        <div class="section-head" style="margin:0 0 14px"><div><h2 style="font-size:16px">内容质量策略</h2><p>质量分 0-100，越低越差；低于对应线即进入该档。保存后热生效，无需重启。</p></div></div>
        <div class="quality-grid">
          <div class="field"><label>拦截线</label><input class="input" type="number" id="qc-block" min="0" max="100" step="1" value="${numVal(cfg.blockThreshold)}"><span class="hint">低于此线直接丢弃</span></div>
          <div class="field"><label>复核线</label><input class="input" type="number" id="qc-review" min="0" max="100" step="1" value="${numVal(cfg.reviewThreshold)}"><span class="hint">低于此线转人工审核</span></div>
          <div class="field"><label>折叠线</label><input class="input" type="number" id="qc-fold" min="0" max="100" step="1" value="${numVal(cfg.foldThreshold)}"><span class="hint">低于此线弱化展示、不进飘屏</span></div>
        </div>
        <div class="quality-grid">
          <div class="field"><label>广告/导流扣分</label><input class="input" type="number" id="qc-w-ad" min="0" max="100" step="1" value="${numVal(cfg.weightAd)}"></div>
          <div class="field"><label>重复/刷屏扣分</label><input class="input" type="number" id="qc-w-repeat" min="0" max="100" step="1" value="${numVal(cfg.weightRepeat)}"></div>
          <div class="field"><label>低质文本扣分</label><input class="input" type="number" id="qc-w-low" min="0" max="100" step="1" value="${numVal(cfg.weightLowQuality)}"></div>
          <div class="field"><label>敏感词替换扣分</label><input class="input" type="number" id="qc-w-sensitive" min="0" max="100" step="1" value="${numVal(cfg.weightSensitive)}"></div>
        </div>
        <div class="stat-row" style="margin:8px 0 16px">
          <label class="check"><input type="checkbox" id="qc-enable-fold" ${Number(cfg.enableFold) === 1 ? 'checked' : ''}> 低质折叠</label>
          <label class="check"><input type="checkbox" id="qc-enable-sensitive" ${Number(cfg.enableSensitiveFilter) === 1 ? 'checked' : ''}> 敏感词过滤</label>
          <label class="check"><input type="checkbox" id="qc-enable-audit" ${Number(cfg.enableManualAudit) === 1 ? 'checked' : ''}> 先审后发</label>
        </div>
        <div class="quality-grid" style="margin-bottom:14px">
          <div class="field"><label>AI 审核前窗口（秒）</label><input class="input" type="number" id="qc-ai-window" min="0" max="600" step="1" value="${numVal(cfg.aiWindowSeconds)}"><div class="hint">0 表示不限制；仅在 AI 审核开启时生效</div></div>
          <div class="field"><label>窗口内最多放行条数</label><input class="input" type="number" id="qc-ai-limit" min="0" max="10000" step="1" value="${numVal(cfg.aiWindowLimit)}"><div class="hint">超出后直接拒绝，不调用 AI</div></div>
          <div class="field"><label>实时弹幕停留时长（秒）</label><input class="input" type="number" id="qc-realtime-ttl" min="1" max="60" step="1" value="${numVal(cfg.realtimeTtlSeconds ?? 5)}"><div class="hint">审核通过的弹幕在右侧列表停留该时长后自动清除</div></div>
          <div class="field"><label>弹幕保留天数</label><input class="input" type="number" id="qc-danmaku-retention" min="0" max="3650" step="1" value="${numVal(cfg.danmakuRetentionDays ?? 7)}"><div class="hint">0 表示永久保留；每天凌晨 3 点自动清理</div></div>
          <div class="field"><label>审计保留天数</label><input class="input" type="number" id="qc-audit-retention" min="0" max="3650" step="1" value="${numVal(cfg.auditRetentionDays ?? 30)}"><div class="hint">治理与审核日志的保留时长，0 表示永久保留</div></div>
        </div>
        <div class="stat-row" style="margin-bottom:14px">
          <span class="hint">快速套用：</span>
          <button class="btn btn-sm" data-preset="loose">宽松</button>
          <button class="btn btn-sm" data-preset="standard">标准</button>
          <button class="btn btn-sm" data-preset="strict">严格</button>
          <span class="hint">套用后仍需点击「保存策略」生效</span>
        </div>
        <button class="btn btn-primary" id="qc-save">保存策略</button>
      </div>

      <div class="panel panel-pad" style="margin-top:18px">
        <div class="section-head" style="margin:0 0 14px"><div><h2 style="font-size:16px">策略预览</h2><p>按当前配置试算一条弹幕，不落库、不广播，调参时先用它验证。</p></div></div>
        <div class="quality-grid" style="grid-template-columns:1fr auto;align-items:end">
          <div class="field"><label>待检测内容</label><input class="input" id="qc-content" maxlength="200" placeholder="例如：加微信 xxx 领福利 / 啊啊啊啊啊啊 / 今晚八点开播"></div>
          <button class="btn" id="qc-preview" style="height:42px">试算</button>
        </div>
        <div id="qc-preview-result"><p class="hint">输入内容后点击「试算」，可以看到质量分、命中维度与最终档位。</p></div>
      </div>

      <div class="panel panel-pad" style="margin-top:18px">
        <div class="section-head" style="margin:0 0 10px"><div><h2 style="font-size:16px">最近策略变更</h2><p>记录谁在什么时间把哪项参数从多少改成了多少。</p></div></div>
        ${changeRows.length ? `<ul class="change-list">${changeRows.map((c) => `<li><span class="faint">${dateText(c.createdAt)}</span> ${esc(c.reason || '—')}</li>`).join('')}</ul>` : '<p class="hint">暂无变更记录，保存一次策略后即可在这里追溯。</p>'}
      </div>

      <div class="panel panel-pad" style="margin-top:18px">
        <div class="section-head" style="margin:0 0 14px"><div><h2 style="font-size:16px">敏感词库</h2><p>共 ${fmt(words.total || wordRows.length)} 条；BLOCK 直接拦截，REVIEW 转人工，REPLACE 替换后参与评分。</p></div></div>
        <form class="word-form" id="word-form">
          <input class="input" id="word-input" maxlength="64" placeholder="敏感词" required>
          <select class="select" id="word-level"><option value="BLOCK">拦截</option><option value="REVIEW">转人工</option><option value="REPLACE">替换</option></select>
          <input class="input" id="word-replacement" maxlength="64" placeholder="替换文本（REPLACE 时生效）">
          <button class="btn btn-primary" type="submit">添加</button>
        </form>
        ${wordRows.length ? `<div class="table-wrap"><table class="table"><thead><tr><th>词条</th><th>级别</th><th>替换文本</th><th>操作</th></tr></thead><tbody>
          ${wordRows.map((w) => `<tr><td>${esc(w.word)}</td><td>${levelText[w.level] || esc(w.level || '拦截')}</td><td>${esc(w.replacement || '—')}</td>
            <td><button class="btn btn-sm btn-danger" data-del-word="${w.id}">删除</button></td></tr>`).join('')}
        </tbody></table></div>` : '<div class="empty" style="padding:28px"><strong>词库为空</strong><p>添加词条后，敏感词维度才会生效。</p></div>'}
      </div>`;

    const presets = {
      loose: { block: 15, review: 35, fold: 55, ad: 30, repeat: 15, low: 15, sensitive: 8 },
      standard: { block: 20, review: 45, fold: 70, ad: 40, repeat: 20, low: 20, sensitive: 10 },
      strict: { block: 30, review: 55, fold: 80, ad: 50, repeat: 30, low: 30, sensitive: 15 }
    };
    $$('[data-preset]', box).forEach((b) => b.addEventListener('click', () => {
      const p = presets[b.dataset.preset];
      if (!p) return;
      $('#qc-block').value = p.block;
      $('#qc-review').value = p.review;
      $('#qc-fold').value = p.fold;
      $('#qc-w-ad').value = p.ad;
      $('#qc-w-repeat').value = p.repeat;
      $('#qc-w-low').value = p.low;
      $('#qc-w-sensitive').value = p.sensitive;
      toast('已套用预设，请点击「保存策略」生效', 'info');
    }));

    $('#qc-save').addEventListener('click', async () => {
      const body = {
        blockThreshold: Number($('#qc-block').value),
        reviewThreshold: Number($('#qc-review').value),
        foldThreshold: Number($('#qc-fold').value),
        weightAd: Number($('#qc-w-ad').value),
        weightRepeat: Number($('#qc-w-repeat').value),
        weightLowQuality: Number($('#qc-w-low').value),
        weightSensitive: Number($('#qc-w-sensitive').value),
        enableFold: $('#qc-enable-fold').checked ? 1 : 0,
        enableSensitiveFilter: $('#qc-enable-sensitive').checked ? 1 : 0,
        enableManualAudit: $('#qc-enable-audit').checked ? 1 : 0,
        aiWindowSeconds: Number($('#qc-ai-window').value),
        aiWindowLimit: Number($('#qc-ai-limit').value),
        realtimeTtlSeconds: Number($('#qc-realtime-ttl').value),
        danmakuRetentionDays: Number($('#qc-danmaku-retention').value),
        auditRetentionDays: Number($('#qc-audit-retention').value)
      };
      if (!(body.blockThreshold < body.reviewThreshold && body.reviewThreshold < body.foldThreshold)) {
        toast('阈值需满足：拦截线 < 复核线 < 折叠线', 'error');
        return;
      }
      try {
        await api('/api/admin/danmaku-config', { method: 'PUT', body });
        toast('策略已保存并热生效', 'success');
        loadAdminTab('quality');
      } catch (err) {
        toast(err.message, 'error');
      }
    });

    $('#qc-preview').addEventListener('click', async () => {
      const content = $('#qc-content').value.trim();
      const out = $('#qc-preview-result');
      if (!content) {
        toast('请输入待检测内容', 'info');
        return;
      }
      try {
        const p = await api('/api/admin/danmaku-quality/preview', { method: 'POST', body: { content } });
        const tierClass = { PASS: 'pass', FOLD: 'fold', REVIEW: 'review', BLOCK: 'block' }[p.tier] || 'pass';
        const tierName = { PASS: '放行', FOLD: '折叠', REVIEW: '转人工', BLOCK: '拦截' }[p.tier] || p.tier;
        out.innerHTML = `<div class="quality-result">
          <div><span class="tier ${tierClass}">${tierName}</span> <span class="muted">质量分</span> <b>${esc(String(p.score))}</b></div>
          <div class="quality-reasons">${(p.reasons || []).length
            ? p.reasons.map((r) => `<span class="chip">${esc(r)}</span>`).join('')
            : '<span class="hint">未命中任何扣分维度</span>'}</div>
          ${p.hitWord ? `<p class="hint">敏感词命中：${esc(p.hitWord)}（${p.sensitiveAction === 'SENSITIVE_BLOCK' ? '直接拦截' : '转人工'}）</p>` : ''}
          <p class="hint">拦截线 ${esc(String(p.blockThreshold))} · 复核线 ${esc(String(p.reviewThreshold))} · 折叠线 ${esc(String(p.foldThreshold))}</p>
        </div>`;
      } catch (err) {
        toast(err.message, 'error');
      }
    });

    $('#word-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      const word = $('#word-input').value.trim();
      if (!word) return;
      const level = $('#word-level').value;
      const replacement = $('#word-replacement').value.trim();
      try {
        await api('/api/admin/sensitive-words', {
          method: 'POST',
          body: { word, level, replacement: replacement || null }
        });
        toast('词条已添加并生效', 'success');
        loadAdminTab('quality');
      } catch (err) {
        toast(err.message, 'error');
      }
    });

    $$('[data-del-word]', box).forEach((b) => b.addEventListener('click', async () => {
      try {
        await api(`/api/admin/sensitive-words/${b.dataset.delWord}`, { method: 'DELETE' });
        toast('已删除', 'success');
        loadAdminTab('quality');
      } catch (err) {
        toast(err.message, 'error');
      }
    }));
  }

  async function adminUsers(box) {
    const page = await api('/api/admin/users?page=1&size=20');
    const rows = page.records || [];
    box.innerHTML = `<div class="panel panel-pad"><div class="section-head" style="margin:0 0 12px"><div><h2 style="font-size:16px">用户管理</h2><p>共 ${fmt(page.total)} 人</p></div></div>
      ${rows.length ? `<div class="table-wrap"><table class="table"><thead><tr><th>ID</th><th>账号</th><th>昵称</th><th>角色</th><th>状态</th><th>操作</th></tr></thead><tbody>
      ${rows.map((u) => `<tr><td>${u.id}</td><td>${esc(u.username)}</td><td>${esc(u.nickname || '—')}</td><td>${roleText(u.role)}</td><td>${Number(u.status) === 1 ? '正常' : '禁用'}</td>
        <td><div class="actions">
          ${u.id === (state.user && state.user.id) ? '<span class="hint">当前登录账号</span>' : `<button class="btn btn-sm" data-toggle-user="${u.id}" data-status="${Number(u.status) === 1 ? 0 : 1}">${Number(u.status) === 1 ? '禁用' : '启用'}</button>`}
          ${u.role === 'ADMIN' ? '' : `<button class="btn btn-sm" data-role-user="${u.id}" data-role="${u.role === 'STREAMER' ? 'USER' : 'STREAMER'}">设为${u.role === 'STREAMER' ? '观众' : '主播'}</button>`}
          ${u.role === 'ADMIN' || u.id === (state.user && state.user.id) ? '' : `<button class="btn btn-sm btn-danger" data-del-user="${u.id}" data-username="${esc(u.username)}">删除</button>`}
        </div></td></tr>`).join('')}
      </tbody></table></div>` : '<div class="empty"><strong>暂无用户</strong></div>'}</div>`;
    $$('[data-toggle-user]', box).forEach((b) => b.addEventListener('click', async () => {
      try { await api(`/api/admin/users/${b.dataset.toggleUser}/status`, { method: 'PUT', body: { status: Number(b.dataset.status) } }); toast('状态已更新', 'success'); loadAdminTab('users'); }
      catch (err) { toast(err.message, 'error'); }
    }));
    $$('[data-role-user]', box).forEach((b) => b.addEventListener('click', async () => {
      try { await api(`/api/admin/users/${b.dataset.roleUser}/role`, { method: 'PUT', body: { role: b.dataset.role } }); toast('角色已更新', 'success'); loadAdminTab('users'); }
      catch (err) { toast(err.message, 'error'); }
    }));
    $$('[data-del-user]', box).forEach((b) => b.addEventListener('click', async () => {
      if (!confirm(`确定删除用户「${b.dataset.username}」？其名下直播间会一并关闭并删除，操作不可恢复。`)) return;
      try {
        await api(`/api/admin/users/${b.dataset.delUser}`, { method: 'DELETE' });
        toast('用户已删除', 'success');
        loadAdminTab('users');
      } catch (err) { toast(err.message, 'error'); }
    }));
  }

  async function adminRooms(box) {
    const page = await api('/api/admin/rooms?page=1&size=20');
    const rows = page.records || [];
    box.innerHTML = `<div class="panel panel-pad"><div class="section-head" style="margin:0 0 12px"><div><h2 style="font-size:16px">直播间管理</h2><p>共 ${fmt(page.total)} 个</p></div></div>
      ${rows.length ? `<div class="table-wrap"><table class="table"><thead><tr><th>ID</th><th>房间</th><th>主播</th><th>状态</th><th>在线</th><th>操作</th></tr></thead><tbody>
      ${rows.map((r) => `<tr><td>${r.id}</td><td>${esc(r.title)}</td><td>${esc(r.streamerName || r.streamerId)}</td><td>${statusText(r.status)}</td><td>${fmt(r.onlineCount)}</td>
        <td><div class="actions">
          <button class="btn btn-sm" data-admin-enter="${r.id}">进入</button>
          <button class="btn btn-sm btn-danger" data-admin-close="${r.id}">强制关播</button>
          <button class="btn btn-sm btn-danger" data-admin-delete="${r.id}">删除</button>
        </div></td></tr>`).join('')}
      </tbody></table></div>` : '<div class="empty"><strong>暂无直播间</strong></div>'}</div>`;
    $$('[data-admin-enter]', box).forEach((b) => b.addEventListener('click', () => { location.hash = '#/room/' + b.dataset.adminEnter; }));
    $$('[data-admin-close]', box).forEach((b) => b.addEventListener('click', async () => {
      if (!confirm('确定强制关闭该直播间？')) return;
      try { await api(`/api/admin/rooms/${b.dataset.adminClose}/close`, { method: 'POST' }); toast('已强制关播', 'success'); loadAdminTab('rooms'); }
      catch (err) { toast(err.message, 'error'); }
    }));
    $$('[data-admin-delete]', box).forEach((b) => b.addEventListener('click', async () => {
      if (!confirm('确定删除该直播间？')) return;
      try { await api(`/api/admin/rooms/${b.dataset.adminDelete}`, { method: 'DELETE' }); toast('已删除', 'success'); loadAdminTab('rooms'); }
      catch (err) { toast(err.message, 'error'); }
    }));
  }

  /* ------------------------------ profile ------------------------------ */

  function renderMe() {
    const view = $('#view');
    if (!state.user) {
      view.innerHTML = `<div class="empty"><strong>请先登录</strong><p>登录后可以修改资料、查看观看历史。</p><div style="margin-top:16px"><button class="btn btn-primary" id="go-login">去登录</button></div></div>`;
      $('#go-login').addEventListener('click', () => openAuth('login'));
      return;
    }
    const u = state.user;
    view.innerHTML = `
      <div class="section-head" style="margin-top:0"><div><h2>个人中心</h2><p>管理你的资料与账号安全。</p></div></div>
      <div class="two-col">
        <div class="panel panel-pad">
          <div style="display:flex;align-items:center;gap:14px;margin-bottom:18px">
            <span class="avatar" style="width:52px;height:52px;font-size:20px">${u.avatar ? `<img src="${esc(u.avatar)}" alt="">` : esc(initial(u.nickname || u.username))}</span>
            <div><h3 style="margin:0;font-size:18px">${esc(u.nickname || u.username)}</h3><span class="muted">${esc(u.username)} · ${roleText(u.role)}</span></div>
          </div>
          <form id="profile-form">
            <div class="field"><label>昵称</label><input class="input" name="nickname" maxlength="64" value="${esc(u.nickname || '')}"></div>
            <div class="field"><label>头像地址</label><input class="input" name="avatar" maxlength="255" value="${esc(u.avatar || '')}" placeholder="https://..."></div>
            <button class="btn btn-primary btn-block" type="submit">保存资料</button>
          </form>
        </div>
        <div class="panel panel-pad">
          <h3 style="margin:0 0 14px;font-size:16px">修改密码</h3>
          <form id="password-form">
            <div class="field"><label>原密码</label><input class="input" type="password" name="oldPassword" required></div>
            <div class="field"><label>新密码</label><input class="input" type="password" name="newPassword" required placeholder="至少 8 位"></div>
            <button class="btn btn-block" type="submit">更新密码</button>
          </form>
          <div class="error-box" style="margin-top:14px">修改密码后所有旧登录会失效，需要重新登录。</div>
          <button class="btn btn-danger btn-block" id="logout-btn" style="margin-top:14px">退出登录</button>
        </div>
      </div>`;
    $('#profile-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      const form = e.currentTarget;
      const btn = $('button[type=submit]', form);
      btn.disabled = true;
      try {
        const user = await api('/api/auth/profile', { method: 'PUT', body: { nickname: form.nickname.value.trim(), avatar: form.avatar.value.trim() } });
        state.user = user || { ...state.user, nickname: form.nickname.value.trim(), avatar: form.avatar.value.trim() };
        renderAuthArea();
        toast('资料已更新', 'success');
      } catch (err) {
        toast(err.message, 'error');
      } finally {
        btn.disabled = false;
      }
    });
    $('#password-form').addEventListener('submit', async (e) => {
      e.preventDefault();
      const form = e.currentTarget;
      try {
        await api('/api/auth/password', { method: 'PUT', body: { oldPassword: form.oldPassword.value, newPassword: form.newPassword.value } });
        toast('密码已更新，请重新登录', 'success');
        clearAuth();
        location.hash = '#/';
      } catch (err) {
        toast(err.message, 'error');
      }
    });
    $('#logout-btn').addEventListener('click', async () => {
      try { await api('/api/auth/logout', { method: 'POST' }); } catch (e) { /* ignore */ }
      clearAuth();
      location.hash = '#/';
      toast('已退出登录', 'success');
    });
  }

  /* ------------------------------ boot ------------------------------ */

  async function init() {
    renderAuthArea();
    if (state.token) {
      try {
        state.user = await api('/api/auth/me');
      } catch (e) {
        clearAuth();
      }
    }
    renderAuthArea();
    window.addEventListener('hashchange', route);
    route();
  }

  init();
})();
