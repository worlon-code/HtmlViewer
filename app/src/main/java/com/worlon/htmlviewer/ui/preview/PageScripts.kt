package com.worlon.htmlviewer.ui.preview

/** What the app adds to the pages it shows. */
internal object PageScripts {

    const val BRIDGE = "htmlViewerDownloads"
    const val DESKTOP_WIDTH = 1280

    /**
     * Gives the app the files that a script on the page makes up. The web view only tells the address of such a
     * file, which is often gone a moment later, and not the name that the page wants for it.
     */
    val downloads = """
(function () {
  if (window.__hvDownloads) return;
  Object.defineProperty(window, '__hvDownloads', { value: true });
  var bridge = window.$BRIDGE;
  if (!bridge) return;
  var made = new Map();
  var create = URL.createObjectURL, revoke = URL.revokeObjectURL;
  URL.createObjectURL = function (thing) {
    var url = create.apply(URL, arguments);
    if (thing instanceof Blob) made.set(url, thing);
    return url;
  };
  URL.revokeObjectURL = function (url) {
    setTimeout(function () { made.delete(url); }, 0);
    return revoke.apply(URL, arguments);
  };
  function send(blob, name) {
    if (blob.size > ${PageView.MAX_MADE_BYTES}) { bridge.tooLarge(name); return; }
    var reader = new FileReader();
    reader.onload = function () {
      bridge.offer(name, blob.type || '', String(reader.result).replace(/^[^,]*,/, ''));
    };
    reader.readAsDataURL(blob);
  }
  function take(link) {
    if (!link || !link.hasAttribute || !link.hasAttribute('download')) return false;
    var url = String(link.href), name = link.getAttribute('download') || '';
    if (made.has(url)) { send(made.get(url), name); return true; }
    if (/^(blob|data):/i.test(url)) {
      fetch(url).then(function (r) { return r.blob(); }).then(function (b) { send(b, name); }, function () { bridge.failed(name); });
      return true;
    }
    return false;
  }
  window.addEventListener('click', function (event) {
    if (event.defaultPrevented || !event.target || !event.target.closest) return;
    if (take(event.target.closest('a[download]'))) event.preventDefault();
  });
  var click = HTMLElement.prototype.click, dispatch = EventTarget.prototype.dispatchEvent;
  HTMLAnchorElement.prototype.click = function () {
    if (this.isConnected || !take(this)) click.call(this);
  };
  HTMLAnchorElement.prototype.dispatchEvent = function (event) {
    if (event && event.type === 'click' && !this.isConnected && take(this)) return true;
    return dispatch.call(this, event);
  };
})();
"""

    /** Lets the page think that the window is as wide as on a computer, whatever it asks for. */
    val desktop = """
(function () {
  function widen() {
    var tags = document.querySelectorAll('meta[name="viewport" i]'), wanted = 'width=$DESKTOP_WIDTH';
    if (!tags.length) {
      var tag = document.createElement('meta');
      tag.name = 'viewport';
      tag.content = wanted;
      if (document.head) document.head.appendChild(tag);
    }
    tags.forEach(function (tag) { if (tag.content !== wanted) tag.content = wanted; });
  }
  if (document.readyState === 'loading') {
    var watcher = new MutationObserver(widen);
    watcher.observe(document, { childList: true, subtree: true });
    document.addEventListener('DOMContentLoaded', function () { watcher.disconnect(); widen(); });
  } else widen();
})();
"""
}
