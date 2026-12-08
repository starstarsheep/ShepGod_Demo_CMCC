(() => {
  const DEFAULT_API = location.origin;
  let saved = '';
  try { saved = localStorage.getItem('live_api_base') || ''; } catch (e) { /* ignore */ }
  const apiBase = (saved || DEFAULT_API).replace(/\/+$/, '');
  window.LIVE_CONFIG = {
    apiBase,
    defaultApiBase: DEFAULT_API,
    setApiBase(value) {
      const next = (value || DEFAULT_API).replace(/\/+$/, '');
      try { localStorage.setItem('live_api_base', next); } catch (e) { /* ignore */ }
      window.LIVE_CONFIG.apiBase = next;
      return next;
    }
  };
})();
