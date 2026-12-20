export const adminStyles = String.raw`  <style>
    :root {
      color-scheme: dark;
      --bg: #0b1118; --bg-top: #101a24; --surface: #121c27; --surface-soft: #172432;
      --line: #223244; --line-strong: #35506a; --text: #edf3f8; --muted: #9aabb9;
      --accent: #39c67b; --accent-soft: rgba(57, 198, 123, 0.12);
      --danger: #ff8d8d; --danger-soft: rgba(255, 141, 141, 0.12);
      --warn: #ffca7a; --warn-soft: rgba(255, 202, 122, 0.12);
      --shadow: 0 16px 40px rgba(0, 0, 0, 0.28); --radius: 16px; --radius-sm: 10px;
      --font: "Segoe UI", "Helvetica Neue", Arial, sans-serif;
      --mono: Consolas, "SFMono-Regular", Menlo, monospace;
    }
    *, *::before, *::after { box-sizing: border-box; }
    html, body { margin: 0; min-height: 100%; }
    body { font-family: var(--font); color: var(--text); background: radial-gradient(900px 420px at 10% -10%, rgba(57, 198, 123, 0.14), transparent 60%), linear-gradient(180deg, var(--bg-top), var(--bg) 260px); line-height: 1.45; }
    button, input, select, textarea { font: inherit; color: inherit; }
    button { cursor: pointer; }
    img { display: block; max-width: 100%; }
    .page { width: min(1280px, calc(100% - 32px)); margin: 0 auto; padding: 28px 0 48px; }
    .topbar { display: flex; align-items: flex-start; justify-content: space-between; gap: 20px; margin-bottom: 24px; flex-wrap: wrap; }
    .brand { display: flex; align-items: center; gap: 12px; margin-bottom: 8px; }
    .brand-mark { width: 14px; height: 14px; border-radius: 4px; background: var(--accent); box-shadow: 0 0 0 5px var(--accent-soft); }
    .eyebrow { margin: 0; color: var(--muted); font-size: 12px; font-weight: 700; letter-spacing: 0.12em; text-transform: uppercase; }
    h1 { margin: 0; font-size: clamp(28px, 4vw, 40px); line-height: 1.1; letter-spacing: -0.02em; }
    .subtitle { margin: 8px 0 0; max-width: 720px; color: var(--muted); font-size: 15px; }
    .topbar-actions { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
    .session-pill { display: none; align-items: center; gap: 10px; padding: 10px 14px; background: var(--surface); border: 1px solid var(--line); border-radius: 999px; color: var(--muted); font-size: 13px; }
    .session-pill.visible { display: inline-flex; }
    .session-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--accent); box-shadow: 0 0 0 4px var(--accent-soft); }
    .panel { background: var(--surface); border: 1px solid var(--line); border-radius: var(--radius); box-shadow: var(--shadow); }
    .login-panel { max-width: 460px; padding: 24px; margin: 40px 0; }
    .panel-title { margin: 0; font-size: 20px; font-weight: 700; }
    .panel-copy { margin: 8px 0 0; color: var(--muted); font-size: 14px; }
    .login-form { display: grid; gap: 14px; margin-top: 20px; }
    .field { display: grid; gap: 6px; }
    .field label { font-size: 13px; font-weight: 600; color: #d7e4ee; }
    .field input, .filter-input, select.filter-input, textarea.filter-input { width: 100%; min-width: 0; padding: 12px 13px; border-radius: var(--radius-sm); border: 1px solid var(--line-strong); background: #0d1620; color: var(--text); outline: none; }
    .field input:focus, .filter-input:focus { border-color: #58d792; box-shadow: 0 0 0 3px rgba(57, 198, 123, 0.16); }
    .btn-primary, .btn-secondary, .btn-action, .btn-danger-soft { border-radius: var(--radius-sm); border: 1px solid transparent; padding: 11px 16px; font-size: 14px; font-weight: 700; }
    .btn-primary { background: var(--accent); color: #072312; }
    .btn-confirm-approve { background: var(--accent); color: #072312; }
    .btn-confirm-reject { background: #ff8d8d; color: #2a0a0a; }
    .btn-secondary { background: transparent; color: var(--text); border-color: var(--line-strong); }
    .btn-secondary:hover { background: var(--surface-soft); }
    .inline-error { display: none; margin-top: 14px; padding: 12px 13px; border-radius: var(--radius-sm); background: var(--danger-soft); border: 1px solid rgba(255, 141, 141, 0.28); color: #ffd3d3; font-size: 13px; }
    .inline-error.visible { display: block; }
    .dashboard { display: none; }
    .dashboard.visible { display: block; }
    .app-shell { display: grid; grid-template-columns: 240px minmax(0, 1fr); gap: 18px; align-items: start; }
    .sidebar { padding: 16px; position: sticky; top: 16px; }
    .sidebar-title { margin: 4px 8px 12px; color: var(--muted); font-size: 12px; font-weight: 700; text-transform: uppercase; letter-spacing: .08em; }
    .nav-item { width: 100%; text-align: left; padding: 12px 14px; margin-bottom: 8px; border-radius: 10px; border: 1px solid transparent; background: transparent; color: var(--muted); font-weight: 700; }
    .nav-item:hover { background: var(--surface-soft); color: var(--text); }
    .nav-item.active { background: var(--accent-soft); border-color: rgba(57, 198, 123, 0.35); color: #baf0d2; }
    .content { min-width: 0; }
    .content-section { display: none; }
    .content-section.active { display: block; }
    .toolbar { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 18px; flex-wrap: wrap; }
    .toolbar-title { margin: 0; font-size: 18px; font-weight: 700; }
    .toolbar-copy { margin: 4px 0 0; color: var(--muted); font-size: 13px; }
    .stats { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-bottom: 18px; }
    .stat { background: var(--surface); border: 1px solid var(--line); border-radius: 14px; padding: 16px; }
    .stat-label { display: block; color: var(--muted); font-size: 12px; font-weight: 700; letter-spacing: 0.04em; text-transform: uppercase; }
    .stat-value { display: block; margin-top: 8px; font-size: 28px; font-weight: 700; line-height: 1; }
    .stat-value.accent { color: var(--accent); } .stat-value.warn { color: var(--warn); } .stat-value.danger { color: var(--danger); }
    .review-panel { overflow: hidden; }
    .panel-header { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 18px 20px; border-bottom: 1px solid var(--line); flex-wrap: wrap; }
    .panel-header h2 { margin: 0; font-size: 18px; } .panel-header p { margin: 4px 0 0; color: var(--muted); font-size: 13px; }
    .filters { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
    .filter-group { display: inline-flex; gap: 6px; align-items: center; flex-wrap: wrap; padding-left: 8px; border-left: 1px solid var(--line); }
    .filter-group:first-of-type { padding-left: 0; border-left: 0; }
    .filter-label { color: var(--muted); font-size: 11px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.05em; }
    .filter-chip { background: transparent; border: 1px solid var(--line-strong); color: var(--muted); padding: 8px 12px; border-radius: 999px; font-size: 12px; font-weight: 700; }
    .filter-chip.active { background: var(--accent-soft); border-color: rgba(57, 198, 123, 0.45); color: #baf0d2; }
    .panel-banner { display: none; margin: 16px 20px 0; padding: 12px 14px; border-radius: var(--radius-sm); font-size: 13px; }
    .panel-banner.visible { display: block; }
    .panel-banner.error { background: var(--danger-soft); border: 1px solid rgba(255, 141, 141, 0.28); color: #ffd3d3; }
    .panel-banner.info { background: rgba(96, 165, 250, 0.1); border: 1px solid rgba(96, 165, 250, 0.24); color: #d7e9ff; }
    .cards { padding: 20px; display: grid; gap: 16px; }
    .card { background: #101922; border: 1px solid var(--line); border-radius: 14px; padding: 18px; }
    .card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 16px; flex-wrap: wrap; }
    .user-row { display: flex; align-items: center; gap: 12px; min-width: 0; }
    .avatar { width: 42px; height: 42px; border-radius: 12px; background: #1d3040; border: 1px solid var(--line-strong); color: #d8efe3; display: flex; align-items: center; justify-content: center; font-size: 14px; font-weight: 800; flex-shrink: 0; }
    .name { margin: 0; font-size: 16px; font-weight: 700; word-break: break-word; }
    .email { margin: 2px 0 0; color: var(--muted); font-size: 13px; word-break: break-word; }
    .uid { margin: 6px 0 0; color: #7f93a5; font-size: 11px; font-family: var(--mono); word-break: break-all; }
    .badges { display: flex; gap: 8px; flex-wrap: wrap; }
    .badge { padding: 6px 10px; border-radius: 999px; font-size: 11px; font-weight: 800; letter-spacing: 0.03em; text-transform: uppercase; border: 1px solid transparent; }
    .badge-owner { color: #ffd89a; background: var(--warn-soft); border-color: rgba(255, 202, 122, 0.28); }
    .badge-renter { color: #b9d7ff; background: rgba(96, 165, 250, 0.12); border-color: rgba(96, 165, 250, 0.28); }
    .badge-admin { color: #d9c7ff; background: rgba(167, 139, 250, 0.14); border-color: rgba(167, 139, 250, 0.28); }
    .badge-pending { color: #d6e3ee; background: rgba(148, 163, 184, 0.12); border-color: rgba(148, 163, 184, 0.28); }
    .badge-active { color: #baf0d2; background: var(--accent-soft); border-color: rgba(57, 198, 123, 0.28); }
    .badge-disabled { color: #ffd3d3; background: var(--danger-soft); border-color: rgba(255, 141, 141, 0.28); }
    .card-divider { height: 1px; background: var(--line); margin: 16px 0 0; }
    .doc-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
    .doc-grid.five { grid-template-columns: repeat(5, minmax(0, 1fr)); }
    .doc { margin: 0; min-width: 0; } .doc-label { display: block; margin-bottom: 8px; color: var(--muted); font-size: 12px; font-weight: 700; }
    .doc-frame { position: relative; aspect-ratio: 4 / 3; border-radius: 12px; overflow: hidden; border: 1px solid var(--line); background: #0a121a; }
    .doc-frame img { width: 100%; height: 100%; object-fit: cover; background: #0a121a; }
    .zoom-btn { appearance: none; position: absolute; right: 10px; bottom: 10px; width: 36px; height: 36px; border: 1px solid rgba(255,255,255,0.18); border-radius: 10px; background: rgba(8,14,20,0.72); color: #fff; display: inline-flex; align-items: center; justify-content: center; padding: 0; }
    .zoom-btn svg { width: 18px; height: 18px; stroke: currentColor; stroke-width: 2; fill: none; }
    .doc-missing { aspect-ratio: 4 / 3; border-radius: 12px; border: 1px dashed #35506a; background: #0c141d; color: #7f93a5; display: flex; flex-direction: column; gap: 8px; align-items: center; justify-content: center; padding: 16px; text-align: center; font-size: 12px; }
    .doc-load-btn { padding: 6px 12px; font-size: 12px; border-radius: 8px; border: 1px solid var(--line-strong); background: var(--surface-soft); color: var(--text); font-weight: 600; }
    .doc-load-btn:disabled { opacity: 0.6; cursor: wait; }
    .meta-line { margin-top: 14px; color: #7f93a5; font-size: 12px; }
    .actions { display: flex; gap: 10px; flex-wrap: wrap; margin-top: 16px; padding-top: 16px; border-top: 1px solid var(--line); }
    .btn-action { background: transparent; color: var(--text); border-color: var(--line-strong); padding: 10px 14px; }
    .btn-approve { color: #baf0d2; border-color: rgba(57, 198, 123, 0.4); background: rgba(57, 198, 123, 0.08); }
    .btn-reject, .btn-danger-soft { color: #ffd3d3; border-color: rgba(255, 141, 141, 0.35); background: rgba(255, 141, 141, 0.06); }
    .table-wrap { overflow-x: auto; } .users-table { width: 100%; border-collapse: collapse; min-width: 760px; }
    .users-table th, .users-table td { padding: 14px 12px; border-bottom: 1px solid var(--line); text-align: left; vertical-align: middle; font-size: 13px; }
    .users-table th { color: var(--muted); font-size: 12px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.04em; }
    .user-name { font-weight: 700; color: var(--text); } .user-sub { color: var(--muted); font-size: 12px; margin-top: 2px; word-break: break-word; }
    .empty { padding: 40px 24px; text-align: center; color: var(--muted); }
    .empty-icon { width: 52px; height: 52px; margin: 0 auto 14px; border-radius: 16px; background: var(--accent-soft); border: 1px solid rgba(57, 198, 123, 0.25); color: var(--accent); display: flex; align-items: center; justify-content: center; font-size: 22px; font-weight: 800; }
    .empty-title { margin: 0; color: var(--text); font-size: 17px; font-weight: 700; } .empty-sub { margin: 6px 0 0; font-size: 13px; }
    .modal { position: fixed; inset: 0; display: none; align-items: center; justify-content: center; padding: 20px; background: rgba(5, 10, 14, 0.72); z-index: 40; }
    .modal.visible { display: flex; } .modal-card { width: min(520px, 100%); background: #121c27; border: 1px solid var(--line-strong); border-radius: 16px; padding: 20px; box-shadow: var(--shadow); }
    .modal-card.preview { width: min(1100px, 100%); padding: 16px; }
    .modal-preview-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 14px; }
    .modal-close { appearance: none; border: 1px solid var(--line-strong); background: transparent; color: var(--text); width: 40px; height: 40px; border-radius: 10px; font-size: 22px; line-height: 1; display: inline-flex; align-items: center; justify-content: center; }
    .modal-preview-frame { border-radius: 12px; overflow: auto; border: 1px solid var(--line); background: #0a121a; max-height: calc(100vh - 170px); }
    .modal-preview-frame img { width: 100%; height: auto; max-height: calc(100vh - 170px); object-fit: contain; margin: 0 auto; }
    .modal-title { margin: 0; font-size: 18px; font-weight: 700; } .modal-copy { margin: 8px 0 0; color: var(--muted); font-size: 13px; }
    .modal textarea { width: 100%; min-height: 120px; margin-top: 16px; padding: 12px 13px; border-radius: var(--radius-sm); border: 1px solid var(--line-strong); background: #0d1620; color: var(--text); resize: vertical; }
    .modal-error { display: none; margin-top: 10px; color: #ffb8b8; font-size: 13px; } .modal-error.visible { display: block; }
    .modal-actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 18px; flex-wrap: wrap; }
    .toast { position: fixed; right: 20px; bottom: 20px; max-width: min(360px, calc(100vw - 40px)); padding: 14px 16px; border-radius: 12px; background: #162433; border: 1px solid #35506a; color: var(--text); box-shadow: var(--shadow); font-size: 13px; opacity: 0; transform: translateY(10px); pointer-events: none; transition: opacity 160ms ease, transform 160ms ease; z-index: 50; }
    .toast.visible { opacity: 1; transform: translateY(0); }
    .property-layout { display: grid; grid-template-columns: minmax(0, 280px) minmax(0, 1fr); gap: 16px; align-items: start; }
    .property-images { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
    .property-images.count-1 { grid-template-columns: 1fr; }
    .property-images.count-1 .doc-frame { aspect-ratio: 4 / 3; }
    .property-images.count-0 { grid-template-columns: 1fr; }
    .property-images .doc-frame, .property-images .doc-missing { aspect-ratio: 1 / 1; }
    .property-payment-box { margin-top: 12px; padding: 10px 12px; border-radius: 10px; border: 1px solid var(--line); background: #0d1620; display: flex; flex-wrap: wrap; gap: 6px 14px; font-size: 12px; color: var(--muted); }
    .property-payment-box strong { color: var(--text); }
    .property-payment-box.paid { border-color: rgba(57, 198, 123, 0.35); background: rgba(57, 198, 123, 0.06); }
    .property-title { margin: 0; font-size: 20px; font-weight: 700; } .property-price { margin: 8px 0 0; font-size: 20px; font-weight: 800; color: #baf0d2; }
    .property-price span { color: var(--muted); font-size: 13px; font-weight: 600; }
    .property-meta { display: flex; flex-wrap: wrap; gap: 8px 14px; margin-top: 14px; color: var(--muted); font-size: 13px; }
    .property-desc { margin: 14px 0 0; color: #cfdae4; font-size: 14px; white-space: pre-wrap; word-break: break-word; }
    @media (max-width: 980px) { .app-shell { grid-template-columns: 1fr; } .sidebar { position: static; display: flex; gap: 8px; overflow-x: auto; padding: 12px; } .sidebar-title { display: none; } .nav-item { width: auto; margin-bottom: 0; white-space: nowrap; } .stats { grid-template-columns: repeat(2, minmax(0, 1fr)); } .property-layout { grid-template-columns: 1fr; } .doc-grid.five { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
    @media (max-width: 700px) { .page { width: min(1280px, calc(100% - 24px)); padding-top: 20px; } .stats { grid-template-columns: 1fr; } .doc-grid, .doc-grid.five { grid-template-columns: 1fr; } .panel-header, .card, .cards { padding-left: 16px; padding-right: 16px; } .users-table { min-width: 640px; } }
  </style>`;