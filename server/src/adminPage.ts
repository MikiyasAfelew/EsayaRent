/**
 * Browser admin console served by the Worker at GET /admin.
 * Login uses Firebase Auth Identity Toolkit; all data operations go through
 * admin-only Worker endpoints. No secret is embedded in this page.
 */
export function renderAdminPage(apiKey: string): string {
  const firebaseApiKey = JSON.stringify(apiKey ?? "");

  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>RentEasy Admin</title>
<style>
  :root {
    color-scheme: dark;
    --bg: #0f172a;
    --surface: #1e293b;
    --surface-2: #273449;
    --border: #334155;
    --text: #e2e8f0;
    --muted: #94a3b8;
    --primary: #818cf8;
    --primary-strong: #4f46e5;
    --green: #10b981;
    --red: #ef4444;
    --amber: #f59e0b;
    --blue: #60a5fa;
  }
  * { box-sizing: border-box; }
  body {
    margin: 0;
    min-height: 100vh;
    background: radial-gradient(circle at top, #1e1b4b 0%, var(--bg) 45%);
    color: var(--text);
    font-family: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif;
    -webkit-font-smoothing: antialiased;
  }
  button, input, textarea { font: inherit; }
  button { cursor: pointer; }
  button:disabled { opacity: 0.55; cursor: not-allowed; }
  .hidden { display: none !important; }

  .login-shell {
    min-height: 100vh;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 24px;
  }
  .login-card {
    width: 100%;
    max-width: 420px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 20px;
    padding: 32px;
    box-shadow: 0 24px 60px rgba(0, 0, 0, 0.35);
  }
  .brand-row { display: flex; align-items: center; gap: 12px; margin-bottom: 20px; }
  .brand-mark {
    width: 44px; height: 44px; border-radius: 12px;
    background: linear-gradient(135deg, var(--primary), var(--primary-strong));
    display: flex; align-items: center; justify-content: center;
    font-weight: 800; font-size: 20px; color: #fff;
  }
  .brand-title { font-size: 22px; font-weight: 800; margin: 0; }
  .brand-sub { color: var(--muted); font-size: 13px; margin: 2px 0 0; }
  .field { display: block; margin-top: 16px; }
  .field-label { display: block; font-size: 13px; color: var(--muted); margin-bottom: 6px; font-weight: 600; }
  .input {
    width: 100%; padding: 12px 14px; border-radius: 12px;
    border: 1px solid var(--border); background: #0f172a; color: var(--text);
    outline: none;
  }
  .input:focus, .textarea:focus { border-color: var(--primary); }
  .btn-primary {
    width: 100%; margin-top: 22px; padding: 13px 16px; border: none;
    border-radius: 12px; background: var(--primary-strong); color: #fff;
    font-weight: 700; font-size: 15px;
  }
  .btn-primary:hover:not(:disabled) { background: #4338ca; }
  .login-error {
    margin-top: 14px; padding: 10px 12px; border-radius: 10px;
    background: rgba(239, 68, 68, 0.12); border: 1px solid rgba(239, 68, 68, 0.35);
    color: #fecaca; font-size: 13px;
  }

  .topbar {
    position: sticky; top: 0; z-index: 20;
    background: rgba(15, 23, 42, 0.9);
    backdrop-filter: blur(10px);
    border-bottom: 1px solid var(--border);
  }
  .topbar-inner {
    max-width: 1120px; margin: 0 auto; padding: 14px 20px;
    display: flex; align-items: center; gap: 12px; flex-wrap: wrap;
  }
  .topbar .brand-mark { width: 38px; height: 38px; font-size: 17px; }
  .topbar-title { font-weight: 800; font-size: 18px; }
  .admin-chip {
    font-size: 12px; color: var(--muted); padding: 6px 10px;
    border: 1px solid var(--border); border-radius: 999px;
    max-width: 240px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  }
  .topbar-spacer { flex: 1; }
  .btn-ghost {
    background: transparent; border: 1px solid var(--border); color: var(--text);
    padding: 9px 14px; border-radius: 10px; font-weight: 600; font-size: 13px;
  }
  .btn-ghost:hover:not(:disabled) { border-color: var(--primary); color: #fff; }

  .container { max-width: 1120px; margin: 0 auto; padding: 24px 20px 80px; }
  .banner {
    margin-bottom: 16px; padding: 12px 14px; border-radius: 12px;
    font-size: 14px; line-height: 1.45;
  }
  .banner.error { background: rgba(239, 68, 68, 0.12); border: 1px solid rgba(239, 68, 68, 0.35); color: #fecaca; }
  .tabs { display: flex; gap: 10px; flex-wrap: wrap; margin-bottom: 20px; }
  .tab {
    display: inline-flex; align-items: center; gap: 10px;
    padding: 10px 16px; border-radius: 999px;
    background: var(--surface); border: 1px solid var(--border);
    color: var(--muted); font-weight: 700; font-size: 14px;
  }
  .tab.active { background: rgba(129, 140, 248, 0.16); border-color: var(--primary); color: #fff; }
  .tab-count {
    min-width: 24px; text-align: center; padding: 2px 7px; border-radius: 999px;
    background: rgba(148, 163, 184, 0.18); font-size: 12px;
  }
  .tab.active .tab-count { background: var(--primary-strong); color: #fff; }

  .stack { display: flex; flex-direction: column; gap: 18px; }
  .card {
    background: var(--surface); border: 1px solid var(--border);
    border-radius: 18px; padding: 18px;
    box-shadow: 0 10px 30px rgba(0, 0, 0, 0.16);
  }
  .card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 14px; flex-wrap: wrap; }
  .who { min-width: 220px; flex: 1; }
  .name { font-size: 17px; font-weight: 800; margin: 0; }
  .email { font-size: 13px; color: var(--muted); margin-top: 3px; word-break: break-word; }
  .badges { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
  .badge {
    display: inline-flex; align-items: center; padding: 5px 10px; border-radius: 999px;
    font-size: 11px; font-weight: 800; letter-spacing: 0.03em; text-transform: uppercase;
  }
  .badge-owner { background: rgba(245, 158, 11, 0.16); color: #fcd34d; border: 1px solid rgba(245, 158, 11, 0.35); }
  .badge-renter { background: rgba(96, 165, 250, 0.14); color: #93c5fd; border: 1px solid rgba(96, 165, 250, 0.32); }
  .badge-pending { background: rgba(245, 158, 11, 0.12); color: #fcd34d; border: 1px solid rgba(245, 158, 11, 0.3); }
  .meta-line { margin-top: 10px; font-size: 12px; color: var(--muted); word-break: break-word; }

  .docs-grid {
    margin-top: 16px; display: grid; gap: 12px;
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  }
  .doc-figure { margin: 0; }
  .thumb {
    width: 100%; aspect-ratio: 4 / 3; object-fit: cover; display: block;
    border-radius: 12px; border: 1px solid var(--border); background: #0f172a;
    cursor: zoom-in;
  }
  .doc-caption { margin-top: 6px; font-size: 12px; color: var(--muted); font-weight: 600; }
  .no-docs { margin-top: 14px; font-size: 13px; color: var(--muted); }

  .property-body { display: flex; gap: 18px; flex-wrap: wrap; }
  .property-media { width: 250px; max-width: 100%; flex: 0 0 auto; }
  .property-media .thumb { aspect-ratio: 16 / 11; }
  .property-media-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
  .property-media-grid .thumb { aspect-ratio: 4 / 3; }
  .property-media-empty {
    width: 100%; aspect-ratio: 16 / 11; border-radius: 12px; border: 1px dashed var(--border);
    display: flex; align-items: center; justify-content: center; color: var(--muted); font-size: 13px;
    background: #0f172a;
  }
  .property-info { flex: 1; min-width: 240px; }
  .property-title { margin: 0; font-size: 18px; font-weight: 800; }
  .property-price { margin-top: 6px; font-size: 16px; font-weight: 800; color: var(--primary); }
  .property-location { margin-top: 4px; color: var(--muted); font-size: 13px; }
  .property-facts {
    display: flex; gap: 8px; flex-wrap: wrap; margin-top: 12px;
  }
  .fact {
    padding: 5px 9px; border-radius: 8px; background: var(--surface-2);
    font-size: 12px; color: var(--text); font-weight: 600;
  }
  .property-desc {
    margin: 12px 0 0; font-size: 14px; line-height: 1.55; color: var(--text);
    white-space: pre-wrap; overflow-wrap: anywhere;
  }

  .actions {
    display: flex; gap: 10px; flex-wrap: wrap; margin-top: 18px;
    padding-top: 16px; border-top: 1px solid var(--border);
  }
  .btn-action {
    border-radius: 11px; padding: 10px 18px; font-weight: 700; font-size: 14px;
    border: 1px solid transparent; color: #fff;
  }
  .btn-approve { background: var(--green); }
  .btn-approve:hover:not(:disabled) { background: #059669; }
  .btn-reject { background: rgba(239, 68, 68, 0.14); border-color: rgba(239, 68, 68, 0.45); color: #fca5a5; }
  .btn-reject:hover:not(:disabled) { background: rgba(239, 68, 68, 0.25); color: #fff; }

  .empty {
    text-align: center; padding: 56px 20px; border: 1px dashed var(--border);
    border-radius: 18px; background: rgba(30, 41, 59, 0.55);
  }
  .empty-icon {
    width: 54px; height: 54px; border-radius: 16px; margin: 0 auto 14px;
    background: rgba(129, 140, 248, 0.12); color: var(--primary);
    display: flex; align-items: center; justify-content: center; font-size: 24px;
  }
  .empty-title { font-size: 16px; font-weight: 800; margin: 0; }
  .empty-sub { font-size: 13px; color: var(--muted); margin: 6px 0 0; }

  .modal-overlay {
    position: fixed; inset: 0; z-index: 60; background: rgba(2, 6, 23, 0.78);
    display: flex; align-items: center; justify-content: center; padding: 20px;
  }
  .modal {
    width: 100%; max-width: 520px; background: var(--surface);
    border: 1px solid var(--border); border-radius: 18px; padding: 22px;
    box-shadow: 0 24px 80px rgba(0, 0, 0, 0.5);
  }
  .modal h3 { margin: 0; font-size: 18px; }
  .modal-sub { margin: 8px 0 14px; color: var(--muted); font-size: 13px; line-height: 1.5; }
  .textarea {
    width: 100%; min-height: 110px; resize: vertical; padding: 12px;
    border-radius: 12px; border: 1px solid var(--border); background: #0f172a;
    color: var(--text); outline: none;
  }
  .modal-hint { margin-top: 8px; color: #fca5a5; font-size: 12px; }
  .modal-actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 16px; }
  .preview-overlay {
    position: fixed; inset: 0; z-index: 70; background: rgba(2, 6, 23, 0.92);
    display: flex; flex-direction: column; align-items: center; justify-content: center;
    gap: 12px; padding: 20px; cursor: zoom-out;
  }
  .preview-image { max-width: 94vw; max-height: 80vh; object-fit: contain; border-radius: 12px; }
  .preview-caption { color: #cbd5e1; font-size: 13px; font-weight: 600; }

  .toast {
    position: fixed; left: 50%; bottom: 28px; transform: translateX(-50%);
    z-index: 80; background: var(--surface); border: 1px solid var(--border);
    color: var(--text); padding: 11px 18px; border-radius: 999px;
    font-size: 14px; font-weight: 600; box-shadow: 0 12px 40px rgba(0, 0, 0, 0.4);
    opacity: 0; pointer-events: none; transition: opacity 0.2s ease;
    max-width: calc(100vw - 32px); text-align: center;
  }
  .toast.show { opacity: 1; }

  @media (max-width: 600px) {
    .login-card { padding: 24px; }
    .card { padding: 15px; }
    .property-media { width: 100%; }
    .topbar-spacer { display: none; }
  }
</style>
</head>
<body>
  <section id="login-view" class="login-shell">
    <div class="login-card">
      <div class="brand-row">
        <div class="brand-mark">R</div>
        <div>
          <h1 class="brand-title">RentEasy Admin</h1>
          <p class="brand-sub">Approve identity verifications and property listings</p>
        </div>
      </div>
      <form id="login-form" autocomplete="on">
        <label class="field">
          <span class="field-label">Admin email</span>
          <input id="login-email" class="input" type="email" autocomplete="username" placeholder="admin@renteasy.app" required />
        </label>
        <label class="field">
          <span class="field-label">Password</span>
          <input id="login-password" class="input" type="password" autocomplete="current-password" placeholder="Enter password" required />
        </label>
        <div id="login-error" class="login-error hidden"></div>
        <button id="login-submit" class="btn-primary" type="submit">Sign In</button>
      </form>
    </div>
  </section>

  <section id="panel-view" class="hidden">
    <header class="topbar">
      <div class="topbar-inner">
        <div class="brand-mark">R</div>
        <div class="topbar-title">RentEasy Admin</div>
        <div id="admin-email" class="admin-chip"></div>
        <div class="topbar-spacer"></div>
        <button id="refresh-btn" class="btn-ghost" type="button">Refresh</button>
        <button id="logout-btn" class="btn-ghost" type="button">Sign Out</button>
      </div>
    </header>
    <main class="container">
      <div id="banner" class="banner error hidden"></div>
      <div class="tabs">
        <button id="tab-verifications" class="tab active" type="button">
          Pending Verifications <span id="count-verifications" class="tab-count">0</span>
        </button>
        <button id="tab-properties" class="tab" type="button">
          Pending Listings <span id="count-properties" class="tab-count">0</span>
        </button>
      </div>
      <div id="verifications-panel"></div>
      <div id="properties-panel" class="hidden"></div>
    </main>
  </section>

  <div id="modal-root"></div>
  <div id="toast" class="toast" role="status" aria-live="polite"></div>

<script>
(function () {
  'use strict';

  var FIREBASE_API_KEY = ${firebaseApiKey};
  var LOGIN_URL = 'https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=';
  var REFRESH_URL = 'https://securetoken.googleapis.com/v1/token?key=';
  var STORAGE_KEYS = {
    idToken: 'reAdminIdToken',
    refreshToken: 'reAdminRefreshToken',
    email: 'reAdminEmail'
  };

  var state = {
    idToken: '',
    refreshToken: '',
    email: '',
    tab: 'verifications',
    verifications: [],
    properties: [],
    loading: false,
    busyId: ''
  };

  var toastTimer = null;

  function $(id) { return document.getElementById(id); }

  function makeEl(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function decodeJwtPayload(token) {
    try {
      var parts = String(token || '').split('.');
      if (parts.length < 2) return {};
      var base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
      var padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
      return JSON.parse(atob(padded));
    } catch (err) {
      return {};
    }
  }

  function saveSession() {
    try {
      sessionStorage.setItem(STORAGE_KEYS.idToken, state.idToken);
      sessionStorage.setItem(STORAGE_KEYS.refreshToken, state.refreshToken);
      sessionStorage.setItem(STORAGE_KEYS.email, state.email);
    } catch (err) { /* sessionStorage may be unavailable */ }
  }

  function clearSession() {
    state.idToken = '';
    state.refreshToken = '';
    state.email = '';
    state.verifications = [];
    state.properties = [];
    state.busyId = '';
    try {
      sessionStorage.removeItem(STORAGE_KEYS.idToken);
      sessionStorage.removeItem(STORAGE_KEYS.refreshToken);
      sessionStorage.removeItem(STORAGE_KEYS.email);
    } catch (err) { /* ignore */ }
  }

  function restoreSession() {
    try {
      state.idToken = sessionStorage.getItem(STORAGE_KEYS.idToken) || '';
      state.refreshToken = sessionStorage.getItem(STORAGE_KEYS.refreshToken) || '';
      state.email = sessionStorage.getItem(STORAGE_KEYS.email) || '';
    } catch (err) {
      state.idToken = '';
    }
  }

  function setBanner(message, type) {
    var banner = $('banner');
    if (!message) {
      banner.textContent = '';
      banner.classList.add('hidden');
      return;
    }
    banner.textContent = message;
    banner.className = 'banner ' + (type === 'error' ? 'error' : 'info');
  }

  function showToast(message) {
    var toast = $('toast');
    toast.textContent = message;
    toast.classList.add('show');
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      toast.classList.remove('show');
    }, 3200);
  }

  function showLoginError(message) {
    var box = $('login-error');
    if (!message) {
      box.textContent = '';
      box.classList.add('hidden');
      return;
    }
    box.textContent = message;
    box.classList.remove('hidden');
  }

  function showLoginView(message) {
    $('panel-view').classList.add('hidden');
    $('login-view').classList.remove('hidden');
    $('login-password').value = '';
    $('login-email').value = state.email || '';
    showLoginError(message || '');
  }

  function handleSessionExpired(message) {
    clearSession();
    showLoginView(message || 'Your session expired. Please sign in again.');
  }

  function setLoading(loading) {
    state.loading = loading;
    var button = $('refresh-btn');
    button.disabled = loading;
    button.textContent = loading ? 'Refreshing...' : 'Refresh';
  }

  function friendlyAuthError(payload) {
    var code = (payload && payload.error && payload.error.message) || '';
    if (code.indexOf('INVALID_LOGIN_CREDENTIALS') >= 0 ||
        code.indexOf('INVALID_PASSWORD') >= 0 ||
        code.indexOf('EMAIL_NOT_FOUND') >= 0) {
      return 'Incorrect email or password.';
    }
    if (code.indexOf('INVALID_EMAIL') >= 0) return 'Enter a valid email address.';
    if (code.indexOf('TOO_MANY_ATTEMPTS_TRY_LATER') >= 0) return 'Too many attempts. Try again later.';
    if (code.indexOf('USER_DISABLED') >= 0) return 'This admin account is disabled.';
    if (code.indexOf('OPERATION_NOT_ALLOWED') >= 0) {
      return 'Email/password sign-in is not enabled for this Firebase project.';
    }
    return 'Sign-in failed. Please try again.';
  }

  async function refreshIdToken() {
    if (!state.refreshToken || !FIREBASE_API_KEY) return false;
    try {
      var response = await fetch(REFRESH_URL + encodeURIComponent(FIREBASE_API_KEY), {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: 'grant_type=refresh_token&refresh_token=' + encodeURIComponent(state.refreshToken)
      });
      var payload = await response.json();
      if (!response.ok || !payload || !payload.id_token) return false;
      state.idToken = payload.id_token;
      state.refreshToken = payload.refresh_token || state.refreshToken;
      saveSession();
      return true;
    } catch (err) {
      return false;
    }
  }

  function envelopeError(payload, status) {
    var message = payload && payload.error && payload.error.message;
    var error = new Error(message || ('Request failed (' + status + ').'));
    error.status = status;
    return error;
  }

  async function authorizedFetch(path, options) {
    options = options || {};
    if (!state.idToken) {
      var missing = new Error('Please sign in again.');
      missing.status = 401;
      throw missing;
    }
    var headers = { 'Authorization': 'Bearer ' + state.idToken };
    if (options.body) headers['Content-Type'] = 'application/json';
    var config = {
      method: options.method || 'GET',
      headers: headers,
      body: options.body
    };
    var response = await fetch(path, config);
    if (response.status === 401 && state.refreshToken) {
      var refreshed = await refreshIdToken();
      if (refreshed) {
        headers['Authorization'] = 'Bearer ' + state.idToken;
        response = await fetch(path, config);
      }
    }
    var payload = null;
    try {
      payload = await response.json();
    } catch (err) {
      payload = null;
    }
    if (!response.ok || !payload || payload.ok !== true) {
      throw envelopeError(payload, response.status);
    }
    return payload.data;
  }

  function formatDate(ms) {
    var value = Number(ms);
    if (!value || !Number.isFinite(value)) return 'Unknown date';
    var date = new Date(value);
    if (isNaN(date.getTime())) return 'Unknown date';
    return date.toLocaleString(undefined, {
      year: 'numeric', month: 'short', day: 'numeric',
      hour: '2-digit', minute: '2-digit'
    });
  }

  function formatPrice(amount, currency) {
    var value = Number(amount);
    var numeric = Number.isFinite(value) ? value.toLocaleString() : String(amount || 0);
    return numeric + ' ' + (currency || 'ETB') + ' / month';
  }

  function safeImageSrc(value) {
    if (typeof value !== 'string') return '';
    var trimmed = value.trim();
    if (trimmed.indexOf('data:image/') === 0 || trimmed.indexOf('https://') === 0) {
      return trimmed;
    }
    return '';
  }

  function closeModal() {
    $('modal-root').replaceChildren();
  }

  function openImagePreview(label, src) {
    var safeSrc = safeImageSrc(src);
    if (!safeSrc) return;
    closeModal();
    var overlay = makeEl('div', 'preview-overlay');
    overlay.setAttribute('role', 'dialog');
    overlay.setAttribute('aria-label', label || 'Document preview');
    var img = makeEl('img', 'preview-image');
    img.src = safeSrc;
    img.alt = label || 'Document preview';
    var caption = makeEl('div', 'preview-caption', (label || 'Document') + ' - click anywhere to close');
    overlay.appendChild(img);
    overlay.appendChild(caption);
    overlay.addEventListener('click', closeModal);
    document.addEventListener('keydown', onPreviewKeydown);
    $('modal-root').replaceChildren(overlay);
  }

  function onPreviewKeydown(event) {
    if (event.key === 'Escape') removePreviewKeydown();
  }

  function removePreviewKeydown() {
    document.removeEventListener('keydown', onPreviewKeydown);
    closeModal();
  }

  function openRejectDialog(title, subtitle, onConfirm) {
    closeModal();
    var overlay = makeEl('div', 'modal-overlay');
    var modal = makeEl('div', 'modal');
    modal.setAttribute('role', 'dialog');
    modal.setAttribute('aria-modal', 'true');
    modal.appendChild(makeEl('h3', '', title));
    modal.appendChild(makeEl('p', 'modal-sub', subtitle));

    var textarea = makeEl('textarea', 'textarea');
    textarea.placeholder = 'Reason for rejection (required)';
    textarea.maxLength = 500;
    modal.appendChild(textarea);

    var hint = makeEl('div', 'modal-hint hidden', 'Please enter a rejection reason.');
    modal.appendChild(hint);

    var actions = makeEl('div', 'modal-actions');
    var cancelBtn = makeEl('button', 'btn-ghost', 'Cancel');
    cancelBtn.type = 'button';
    cancelBtn.addEventListener('click', closeModal);
    var confirmBtn = makeEl('button', 'btn-action btn-reject', 'Reject');
    confirmBtn.type = 'button';
    confirmBtn.addEventListener('click', function () {
      var reason = textarea.value.trim();
      if (!reason) {
        hint.classList.remove('hidden');
        textarea.focus();
        return;
      }
      closeModal();
      onConfirm(reason);
    });
    actions.appendChild(cancelBtn);
    actions.appendChild(confirmBtn);
    modal.appendChild(actions);
    overlay.appendChild(modal);
    overlay.addEventListener('click', function (event) {
      if (event.target === overlay) closeModal();
    });
    $('modal-root').replaceChildren(overlay);
    setTimeout(function () { textarea.focus(); }, 0);
  }

  function createZoomImage(label, src) {
    var safeSrc = safeImageSrc(src);
    if (!safeSrc) return null;
    var img = makeEl('img', 'thumb');
    img.src = safeSrc;
    img.alt = label;
    img.loading = 'lazy';
    img.addEventListener('click', function () {
      openImagePreview(label, safeSrc);
    });
    return img;
  }

  function buildFigure(label, src) {
    var img = createZoomImage(label, src);
    if (!img) return null;
    var figure = makeEl('figure', 'doc-figure');
    figure.appendChild(img);
    figure.appendChild(makeEl('figcaption', 'doc-caption', label));
    return figure;
  }

  function buildVerificationCard(item) {
    var card = makeEl('article', 'card');
    var head = makeEl('div', 'card-head');
    var who = makeEl('div', 'who');
    who.appendChild(makeEl('p', 'name', item.userName || 'Unnamed applicant'));
    if (item.userEmail) who.appendChild(makeEl('div', 'email', item.userEmail));
    head.appendChild(who);

    var badges = makeEl('div', 'badges');
    badges.appendChild(makeEl('span', 'badge ' + (item.isOwner ? 'badge-owner' : 'badge-renter'),
      item.isOwner ? 'Owner Application' : 'Renter Verification'));
    badges.appendChild(makeEl('span', 'badge badge-pending', 'Pending Review'));
    head.appendChild(badges);
    card.appendChild(head);

    card.appendChild(makeEl('div', 'meta-line', 'Submitted ' + formatDate(item.submittedAt) + ' - UID ' + item.uid));

    var docs = item.documents || {};
    var entries = [
      ['ID Front', docs.idFront],
      ['ID Back', docs.idBack],
      ['Liveness Selfie', docs.selfie],
      ['Ownership Proof', docs.ownershipProof],
      ['Business License', docs.businessLicense]
    ];
    var grid = makeEl('div', 'docs-grid');
    var docCount = 0;
    entries.forEach(function (entry) {
      var figure = buildFigure(entry[0], entry[1]);
      if (figure) {
        grid.appendChild(figure);
        docCount += 1;
      }
    });
    if (docCount > 0) {
      card.appendChild(grid);
    } else {
      card.appendChild(makeEl('div', 'no-docs', 'No inline document images were attached to this submission.'));
    }

    var actions = makeEl('div', 'actions');
    var busy = state.busyId === 'v:' + item.uid;
    var approveBtn = makeEl('button', 'btn-action btn-approve', busy ? 'Working...' : 'Approve Verification');
    approveBtn.type = 'button';
    approveBtn.disabled = busy;
    approveBtn.addEventListener('click', function () {
      decideVerification(item, 'APPROVE', '');
    });
    var rejectBtn = makeEl('button', 'btn-action btn-reject', 'Reject');
    rejectBtn.type = 'button';
    rejectBtn.disabled = busy;
    rejectBtn.addEventListener('click', function () {
      var whoLabel = item.userName || item.userEmail || item.uid;
      openRejectDialog(
        'Reject verification',
        'Reject the verification for ' + whoLabel + '? The applicant will see your reason.',
        function (reason) { decideVerification(item, 'REJECT', reason); }
      );
    });
    actions.appendChild(approveBtn);
    actions.appendChild(rejectBtn);
    card.appendChild(actions);

    return card;
  }

  function buildPropertyCard(item) {
    var card = makeEl('article', 'card');
    var head = makeEl('div', 'card-head');
    var who = makeEl('div', 'who');
    who.appendChild(makeEl('p', 'name', item.title || 'Untitled listing'));
    who.appendChild(makeEl('div', 'email', 'Owner: ' + (item.ownerName || 'Unknown') + ' - UID ' + (item.ownerId || 'Unknown')));
    head.appendChild(who);
    var badges = makeEl('div', 'badges');
    badges.appendChild(makeEl('span', 'badge badge-renter', String(item.category || 'HOUSE')));
    var payStatus = String(item.listingPaymentStatus || 'UNPAID').toUpperCase();
    var feeTotal = Number(item.listingFeePaidTotal || 0);
    var payLabel = payStatus === 'PAID' ? 'PAID (' + feeTotal + ' ETB)' : payStatus;
    var payBadgeClass = payStatus === 'PAID' ? 'badge badge-owner' : 'badge badge-pending';
    badges.appendChild(makeEl('span', payBadgeClass, payLabel));
    badges.appendChild(makeEl('span', 'badge badge-pending', String(item.status || 'PENDING_REVIEW')));
    head.appendChild(badges);
    card.appendChild(head);

    var body = makeEl('div', 'property-body');
    var media = makeEl('div', 'property-media');
    var images = Array.isArray(item.images) ? item.images.filter(function (value) { return !!safeImageSrc(value); }) : [];
    if (images.length === 0) {
      media.appendChild(makeEl('div', 'property-media-empty', 'No photo attached'));
    } else if (images.length === 1) {
      media.appendChild(createZoomImage('Property photo', images[0]));
    } else {
      var mediaGrid = makeEl('div', 'property-media-grid');
      images.slice(0, 4).forEach(function (src, index) {
        var img = createZoomImage('Property photo ' + (index + 1), src);
        if (img) mediaGrid.appendChild(img);
      });
      media.appendChild(mediaGrid);
    }
    body.appendChild(media);

    var info = makeEl('div', 'property-info');
    info.appendChild(makeEl('p', 'property-title', item.title || 'Untitled listing'));
    info.appendChild(makeEl('div', 'property-price', formatPrice(item.pricePerMonth, item.currency)));
    var locationText = [item.location, item.district].filter(Boolean).join(' - ') || 'Location not provided';
    info.appendChild(makeEl('div', 'property-location', locationText));

    var facts = makeEl('div', 'property-facts');
    facts.appendChild(makeEl('span', 'fact', String(item.bedrooms || 0) + ' beds'));
    facts.appendChild(makeEl('span', 'fact', String(item.bathrooms || 0) + ' baths'));
    facts.appendChild(makeEl('span', 'fact', String(item.areaM2 || 0) + ' m2'));
    info.appendChild(facts);

    if (item.description) {
      info.appendChild(makeEl('p', 'property-desc', item.description));
    }
    info.appendChild(makeEl('div', 'meta-line', 'Submitted ' + formatDate(item.createdAt) + ' - Listing ID ' + item.id));
    body.appendChild(info);
    card.appendChild(body);

    var actions = makeEl('div', 'actions');
    var busy = state.busyId === 'p:' + item.id;
    var approveBtn = makeEl('button', 'btn-action btn-approve', busy ? 'Working...' : 'Approve Listing');
    approveBtn.type = 'button';
    approveBtn.disabled = busy;
    approveBtn.addEventListener('click', function () {
      decideProperty(item, 'APPROVE', '');
    });
    var changesBtn = makeEl('button', 'btn-action', 'Request Changes');
    changesBtn.type = 'button';
    changesBtn.disabled = busy;
    changesBtn.addEventListener('click', function () {
      openRejectDialog(
        'Request Listing Changes',
        'Write adjustment instructions for "' + (item.title || 'this listing') + '". The owner can edit and resubmit without paying again.',
        function (comment) { decideProperty(item, 'REQUEST_CHANGES', comment); }
      );
    });
    var rejectBtn = makeEl('button', 'btn-action btn-reject', 'Reject');
    rejectBtn.type = 'button';
    rejectBtn.disabled = busy;
    rejectBtn.addEventListener('click', function () {
      openRejectDialog(
        'Reject listing',
        'Reject "' + (item.title || 'this listing') + '"? The owner will see your reason.',
        function (reason) { decideProperty(item, 'REJECT', reason); }
      );
    });
    actions.appendChild(approveBtn);
    actions.appendChild(changesBtn);
    actions.appendChild(rejectBtn);
    card.appendChild(actions);

    return card;
  }

  function buildEmptyState(icon, title, subtitle) {
    var empty = makeEl('div', 'empty');
    empty.appendChild(makeEl('div', 'empty-icon', icon));
    empty.appendChild(makeEl('p', 'empty-title', title));
    empty.appendChild(makeEl('p', 'empty-sub', subtitle));
    return empty;
  }

  function render() {
    $('count-verifications').textContent = String(state.verifications.length);
    $('count-properties').textContent = String(state.properties.length);

    var tabVerifications = $('tab-verifications');
    var tabProperties = $('tab-properties');
    tabVerifications.classList.toggle('active', state.tab === 'verifications');
    tabProperties.classList.toggle('active', state.tab === 'properties');

    var verificationsPanel = $('verifications-panel');
    var propertiesPanel = $('properties-panel');
    verificationsPanel.classList.toggle('hidden', state.tab !== 'verifications');
    propertiesPanel.classList.toggle('hidden', state.tab !== 'properties');

    verificationsPanel.replaceChildren();
    if (state.verifications.length === 0) {
      verificationsPanel.appendChild(buildEmptyState(
        'ID',
        'No pending verifications',
        'New identity submissions from renters and owners will appear here.'
      ));
    } else {
      var vStack = makeEl('div', 'stack');
      state.verifications.forEach(function (item) {
        vStack.appendChild(buildVerificationCard(item));
      });
      verificationsPanel.appendChild(vStack);
    }

    propertiesPanel.replaceChildren();
    if (state.properties.length === 0) {
      propertiesPanel.appendChild(buildEmptyState(
        'H',
        'No pending listings',
        'New property listings submitted by owners will appear here for approval.'
      ));
    } else {
      var pStack = makeEl('div', 'stack');
      state.properties.forEach(function (item) {
        pStack.appendChild(buildPropertyCard(item));
      });
      propertiesPanel.appendChild(pStack);
    }
  }

  async function refreshAll() {
    setBanner('', 'error');
    setLoading(true);
    try {
      var results = await Promise.all([
        authorizedFetch('/admin/verifications?status=PENDING_REVIEW'),
        authorizedFetch('/admin/properties?status=PENDING_REVIEW'),
        authorizedFetch('/admin/properties?status=PENDING')
      ]);
      var verificationData = results[0] || {};
      var pendingReviewProps = (results[1] && Array.isArray(results[1].properties)) ? results[1].properties : [];
      var legacyPendingProps = (results[2] && Array.isArray(results[2].properties)) ? results[2].properties : [];
      state.verifications = Array.isArray(verificationData.verifications) ? verificationData.verifications : [];
      state.properties = pendingReviewProps.concat(legacyPendingProps);
      state.busyId = '';
      render();
    } catch (err) {
      if (err && err.status === 401) {
        handleSessionExpired('Your session expired. Please sign in again.');
        return;
      }
      setBanner((err && err.message) || 'Could not load admin data.', 'error');
      state.busyId = '';
      render();
    } finally {
      setLoading(false);
    }
  }

  async function decideVerification(item, decision, reason) {
    if (state.busyId) return;
    state.busyId = 'v:' + item.uid;
    render();
    try {
      var payload = { decision: decision };
      if (reason) payload.reason = reason;
      await authorizedFetch(
        '/admin/verifications/' + encodeURIComponent(item.uid) + '/decision',
        { method: 'POST', body: JSON.stringify(payload) }
      );
      state.busyId = '';
      showToast(decision === 'APPROVE' ? 'Verification approved.' : 'Verification rejected.');
      await refreshAll();
    } catch (err) {
      state.busyId = '';
      if (err && err.status === 401) {
        handleSessionExpired('Your session expired. Please sign in again.');
        return;
      }
      setBanner((err && err.message) || 'Could not update verification.', 'error');
      render();
    }
  }

  async function decideProperty(item, decision, reason) {
    if (state.busyId) return;
    state.busyId = 'p:' + item.id;
    render();
    try {
      var payload = { decision: decision };
      if (reason) payload.comment = reason;
      await authorizedFetch(
        '/admin/properties/' + encodeURIComponent(item.id) + '/review',
        { method: 'POST', body: JSON.stringify(payload) }
      );
      state.busyId = '';
      var msg = decision === 'APPROVE'
        ? 'Listing approved and published.'
        : (decision === 'REQUEST_CHANGES' ? 'Adjustment comment sent to owner.' : 'Listing rejected.');
      showToast(msg);
      await refreshAll();
    } catch (err) {
      state.busyId = '';
      if (err && err.status === 401) {
        handleSessionExpired('Your session expired. Please sign in again.');
        return;
      }
      setBanner((err && err.message) || 'Could not update listing.', 'error');
      render();
    }
  }

  async function openPanel() {
    var claims = decodeJwtPayload(state.idToken);
    if (claims.admin !== true) {
      clearSession();
      showLoginView('This account does not have admin access.');
      return;
    }
    $('admin-email').textContent = state.email || claims.email || 'Admin';
    $('login-view').classList.add('hidden');
    $('panel-view').classList.remove('hidden');
    await refreshAll();
  }

  async function submitLogin(event) {
    event.preventDefault();
    showLoginError('');
    if (!FIREBASE_API_KEY) {
      showLoginError('The admin panel is missing its Firebase web API key configuration.');
      return;
    }
    var email = $('login-email').value.trim();
    var password = $('login-password').value;
    var submit = $('login-submit');
    submit.disabled = true;
    submit.textContent = 'Signing in...';
    try {
      var response = await fetch(LOGIN_URL + encodeURIComponent(FIREBASE_API_KEY), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email: email, password: password, returnSecureToken: true })
      });
      var payload = await response.json();
      if (!response.ok || !payload || !payload.idToken) {
        showLoginError(friendlyAuthError(payload));
        return;
      }
      var claims = decodeJwtPayload(payload.idToken);
      if (claims.admin !== true) {
        showLoginError('This account does not have admin access.');
        return;
      }
      state.idToken = payload.idToken;
      state.refreshToken = payload.refreshToken || '';
      state.email = payload.email || email;
      saveSession();
      $('login-password').value = '';
      await openPanel();
    } catch (err) {
      showLoginError('Unable to reach the sign-in service. Check your connection and try again.');
    } finally {
      submit.disabled = false;
      submit.textContent = 'Sign In';
    }
  }

  function bindEvents() {
    $('login-form').addEventListener('submit', submitLogin);
    $('refresh-btn').addEventListener('click', function () { refreshAll(); });
    $('logout-btn').addEventListener('click', function () {
      clearSession();
      showLoginView('');
    });
    $('tab-verifications').addEventListener('click', function () {
      state.tab = 'verifications';
      render();
    });
    $('tab-properties').addEventListener('click', function () {
      state.tab = 'properties';
      render();
    });
    document.addEventListener('keydown', function (event) {
      if (event.key === 'Escape' && $('modal-root').children.length > 0) {
        removePreviewKeydown();
      }
    });
  }

  bindEvents();
  restoreSession();
  if (state.idToken) {
    openPanel();
  } else {
    showLoginView('');
  }
})();
</script>
</body>
</html>`;
}
