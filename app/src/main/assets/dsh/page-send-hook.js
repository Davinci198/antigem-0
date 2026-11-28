/* dsh page send hook — notifies the app when the user sends a message in the harness page.

   The harness hands a session to one client at a time. The chat keeps its sdk process warm
   between turns, so a send typed in the page can find the claim parked with the chat. This
   hook fires on the capture phase of the send gesture — before the GUI's own handler runs —
   so the app can close its warm process first and the page's harness gets the claim.

   Selectors are deliberately generic: the 0.2.x GUI is a desktop layout and the composer's
   send control varies (icon button, aria-label, data-testid, Enter key). Anything matching
   "send" is treated as the send control; Enter without modifiers in an editable field counts
   too. At worst a wrong positive closes a warm process early, which only costs the next chat
   turn a boot it would have paid anyway.
*/
(function () {
  'use strict';
  if (window.__dshSendHookInstalled) return;
  window.__dshSendHookInstalled = true;

  var lastFired = 0;
  function notify() {
    var now = Date.now();
    if (now - lastFired < 800) return; // one release per gesture, not per matching node
    lastFired = now;
    try {
      if (window.AndroidDSH && typeof window.AndroidDSH.onPageMessageSent === 'function') {
        window.AndroidDSH.onPageMessageSent();
      }
    } catch (e) { /* the bridge is optional; never break the page */ }
  }

  function sendSelectorMatch(el) {
    if (!el || el.nodeType !== 1) return false;
    var tag = (el.tagName || '').toLowerCase();
    var role = (el.getAttribute('role') || '').toLowerCase();
    // Real controls only: the harness GUI is a desktop layout, so the send affordance is a button or a link.
    if (tag !== 'button' && tag !== 'a' && role !== 'button') return false;
    // The element's own labels. Walking up to any ancestor whose class contains "send" also matched transcript nodes
    // such as "message-sender", so an ordinary tap in the conversation closed the chat's warm process.
    var haystack = [el.getAttribute('aria-label'), el.getAttribute('title'), el.getAttribute('data-testid'), el.getAttribute('data-test'), el.getAttribute('data-cy'), el.id]
      .map(function (v) { return (v || '').toString().toLowerCase(); })
      .join(' ');
    return haystack.indexOf('send') !== -1;
  }

  document.addEventListener('click', function (ev) {
    // The click may land on an icon inside the button, so a few ancestors are checked — a few, not the whole tree.
    var el = ev.target;
    var depth = 0;
    while (el && el !== document && depth < 4) {
      if (sendSelectorMatch(el)) { notify(); return; }
      el = el.parentElement;
      depth++;
    }
  }, true);

  document.addEventListener('keydown', function (ev) {
    if (ev.key !== 'Enter' || ev.shiftKey || ev.ctrlKey || ev.metaKey || ev.altKey) return;
    var el = ev.target;
    var editable = el && (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT' || el.isContentEditable);
    if (editable) notify();
  }, true);
})();
