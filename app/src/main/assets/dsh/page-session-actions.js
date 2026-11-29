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

  var BTN = 'position:fixed;right:0;top:52%;z-index:2147483000;width:26px;height:64px;' +
    'border-radius:14px 0 0 14px;border:none;background:#1f2937;color:#fff;font-size:15px;' +
    'box-shadow:-2px 2px 10px rgba(0,0,0,.35);display:flex;align-items:center;justify-content:center;';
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
    var picked = {};

    var panel = el('div', PANEL);
    var head = el('div', ROW);
    head.appendChild(el('div', NAME + 'font-weight:600;', 'Delete sessions'));
    var close = el('button', CLOSE, 'Close');
    close.onclick = function () { panel.remove(); };
    head.appendChild(close);
    panel.appendChild(head);

    var count = el('div', ROW + 'color:#666;font-size:12px;', 'Tap a row to select it. 0 selected');
    panel.appendChild(count);

    var list = el('div', 'flex:1;overflow:auto;');
    if (!rows.length) list.appendChild(el('div', ROW, 'No sessions on disk.'));
    rows.forEach(function (r) {
      var row = el('div', ROW);
      var mark = el('div', 'width:20px;height:20px;border:2px solid #9ca3af;border-radius:5px;flex:none;');
      row.appendChild(mark);
      row.appendChild(el('div', NAME, r.title || r.id));
      row.onclick = function () {
        picked[r.id] = !picked[r.id];
        mark.style.background = picked[r.id] ? '#2563eb' : 'transparent';
        mark.style.borderColor = picked[r.id] ? '#2563eb' : '#9ca3af';
        var n = 0; for (var k in picked) if (picked[k]) n++;
        count.textContent = 'Tap a row to select it. ' + n + ' selected';
      };
      list.appendChild(row);
    });
    panel.appendChild(list);

    var bar = el('div', ROW + 'justify-content:flex-end;');
    var del = el('button', DEL, 'Delete selected');
    del.onclick = function () {
      var ids = [];
      for (var k in picked) if (picked[k]) ids.push(k);
      if (!ids.length) return;
      if (!window.confirm('Delete ' + ids.length + ' session(s)?\n\nThis removes them from the harness too.')) return;
      try { b.deleteSessions(ids.join(',')); } catch (e) {}
      panel.remove();
      setTimeout(function () { location.reload(); }, 900);
    };
    bar.appendChild(del);
    panel.appendChild(bar);
    document.body.appendChild(panel);
  }

  function install() {
    if (!document.body || document.getElementById('dsh-delete-btn')) return;
    var btn = el('button', BTN, '\u2715');
    btn.id = 'dsh-delete-btn';
    btn.setAttribute('aria-label', 'Delete sessions');
    btn.onclick = openPanel;
    document.body.appendChild(btn);
  }

  install();
  setInterval(install, 1500);
})();

/* Diagnostic probe: report how the GUI stores the selected session, so the app can open the
   conversation the chat is in instead of whatever the page remembered. Log only, no changes. */
(function () {
  'use strict';
  if (window.__dshPageProbe) return;
  window.__dshPageProbe = true;
  function probe() {
    try {
      var b = window.AndroidDSH;
      if (!b || typeof b.logPageInfo !== 'function') return;
      var keys = Object.keys(localStorage);
      var attrs = {};
      var nodes = document.querySelectorAll('[data-session-id],[data-id],[data-testid],[data-session]');
      for (var i = 0; i < nodes.length && i < 6; i++) {
        var n = nodes[i];
        attrs[n.tagName.toLowerCase()] = Array.prototype.slice.call(n.attributes)
          .map(function (a) { return a.name + '=' + String(a.value).slice(0, 40); }).join(' ');
      }
      b.logPageInfo(JSON.stringify({
        url: location.href,
        keys: keys,
        storage: keys.slice(0, 12).map(function (k) {
          return k + '=' + String(localStorage.getItem(k)).slice(0, 60);
        }),
        rows: document.querySelectorAll('[data-session-id],[data-session]').length,
        attrs: attrs
      }));
    } catch (e) { /* never break the page */ }
  }
  setTimeout(probe, 2500);
})();
