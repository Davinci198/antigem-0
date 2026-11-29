/* dsh page session actions — a floating button that lists the harness sessions
   and lets the user delete one. The harness owns the page, so this never edits
   its DOM: it adds its own fixed overlay and calls the AndroidDSH bridge. */
(function () {
  'use strict';
  if (window.__dshDeleteInstalled) return;
  window.__dshDeleteInstalled = true;

  function el(tag, style, text) {
    var n = document.createElement(tag);
    n.setAttribute('style', style);
    if (text != null) n.textContent = text;
    return n;
  }

  var BTN = 'position:fixed;left:12px;bottom:74px;z-index:2147483000;width:46px;height:46px;' +
    'border-radius:23px;border:none;background:#1f2937;color:#fff;font-size:20px;' +
    'box-shadow:0 4px 14px rgba(0,0,0,.35);display:flex;align-items:center;justify-content:center;';
  var PANEL = 'position:fixed;left:12px;right:12px;bottom:130px;top:90px;z-index:2147483001;' +
    'background:#fff;color:#111;border-radius:14px;box-shadow:0 8px 30px rgba(0,0,0,.4);' +
    'display:flex;flex-direction:column;overflow:hidden;font:14px system-ui,sans-serif;';
  var ROW = 'display:flex;align-items:center;gap:8px;padding:10px 12px;border-bottom:1px solid #eee;';
  var NAME = 'flex:1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;';
  var DEL = 'border:none;background:#dc2626;color:#fff;border-radius:8px;padding:6px 10px;font-size:13px;';
  var CLOSE = 'border:none;background:#e5e7eb;color:#111;border-radius:8px;padding:6px 10px;font-size:13px;';

  function bridge() {
    try { return window.AndroidDSH || null; } catch (e) { return null; }
  }

  function openPanel() {
    var b = bridge();
    if (!b) return;
    var rows = [];
    try { rows = JSON.parse(b.sessionsJson() || '[]'); } catch (e) { rows = []; }

    var panel = el('div', PANEL);
    var head = el('div', ROW);
    head.appendChild(el('div', NAME + 'font-weight:600;', 'Delete a session'));
    var close = el('button', CLOSE, 'Close');
    close.onclick = function () { panel.remove(); };
    head.appendChild(close);
    panel.appendChild(head);

    var list = el('div', 'flex:1;overflow:auto;');
    if (!rows.length) list.appendChild(el('div', ROW, 'No sessions on disk.'));
    rows.forEach(function (r) {
      var row = el('div', ROW);
      row.appendChild(el('div', NAME, r.title || r.id));
      var del = el('button', DEL, 'Delete');
      del.onclick = function () {
        if (!window.confirm('Delete "' + (r.title || r.id) + '"?\n\nThis removes it from the harness too.')) return;
        try { b.deleteSession(r.id); } catch (e) {}
        row.remove();
        setTimeout(function () { location.reload(); }, 700);
      };
      row.appendChild(del);
      list.appendChild(row);
    });
    panel.appendChild(list);
    document.body.appendChild(panel);
  }

  function install() {
    if (!document.body || document.getElementById('dsh-delete-btn')) return;
    var btn = el('button', BTN, '\u2715');
    btn.id = 'dsh-delete-btn';
    btn.setAttribute('aria-label', 'Delete a session');
    btn.onclick = openPanel;
    document.body.appendChild(btn);
  }

  install();
  setInterval(install, 1500);
})();
