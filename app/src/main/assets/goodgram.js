/*
 * Goodgram page script. Injected into instagram.com before the page's own scripts.
 * Needs window.__GG_CONFIG (from BrowserActivity) and window.GG_SELECTORS (selectors.js).
 *
 * Does four things:
 *   1. privacy: hides battery and motion-sensor APIs from the page
 *   2. gate:    keeps in-page navigation inside the current mode (rules come from Mode.kt)
 *   3. hide:    removes suggested/sponsored content and everything after "all caught up"
 *   4. reels:   Reels mode shows only videos; a single reel can't roll into the next one
 */
(function () {
  'use strict';
  if (window.__GG_LOADED) return;
  window.__GG_LOADED = true;

  var CFG = window.__GG_CONFIG || { mode: 'ALL', home: '/', rules: [], css: '' };
  var SEL = window.GG_SELECTORS;
  var RULES = CFG.rules.map(function (r) { return { re: new RegExp(r.pattern), redirect: r.redirect }; });

  /* ---------- 1. privacy ---------- */

  function removeApi(target, name) {
    try { Object.defineProperty(target, name, { value: undefined, configurable: true, writable: false }); } catch (e) {}
  }
  removeApi(Navigator.prototype, 'getBattery');
  ['DeviceMotionEvent', 'DeviceOrientationEvent', 'AmbientLightSensor', 'Accelerometer', 'Gyroscope',
    'Magnetometer', 'LinearAccelerationSensor', 'AbsoluteOrientationSensor', 'RelativeOrientationSensor']
    .forEach(function (name) { removeApi(window, name); });

  if (window.top !== window) return; // the rest only matters in the main page

  /* ---------- 2. gate ---------- */

  function redirectFor(pathAndQuery) {
    for (var i = 0; i < RULES.length; i++) {
      if (RULES[i].re.test(pathAndQuery)) return RULES[i].redirect;
    }
    return null;
  }

  var lastUrl = location.pathname + location.search;
  var lastClick = 0;
  var redirects = []; // timestamps, to stop a redirect loop if Instagram fights back

  document.addEventListener('click', function () { lastClick = Date.now(); }, true);

  function go(target) {
    var now = Date.now();
    redirects = redirects.filter(function (t) { return now - t < 10000; });
    if (redirects.length >= 4) return; // give up rather than loop forever
    redirects.push(now);
    location.replace(target);
  }

  function onUrlChange() {
    var url = location.pathname + location.search;
    if (url === lastUrl) return;
    var previous = lastUrl;
    lastUrl = url;

    var target = redirectFor(url);
    if (target && target !== url) { go(target); return; }

    // A reel that changes to a different reel without a tap is auto-advance/swipe: undo it.
    var was = previous.match(SEL.reelPath);
    var is = location.pathname.match(SEL.reelPath);
    if (was && is && was[1] !== is[1] && Date.now() - lastClick > 1200) {
      lastUrl = previous;
      go(previous);
      return;
    }
    scheduleScan(true);
  }

  ['pushState', 'replaceState'].forEach(function (name) {
    var original = history[name];
    history[name] = function () {
      var result = original.apply(this, arguments);
      try { onUrlChange(); } catch (e) {}
      return result;
    };
  });
  window.addEventListener('popstate', onUrlChange);
  setInterval(onUrlChange, 500);

  // The very first page (full load) is already checked natively, but check again in case
  // this script is running without the native gate.
  var first = redirectFor(lastUrl);
  if (first && first !== lastUrl) { go(first); return; }

  /* ---------- 3. hide ---------- */

  function installCss() {
    if (document.getElementById('gg-style')) return;
    var root = document.documentElement;
    if (!root) return;
    root.setAttribute('data-gg-mode', CFG.mode);
    var style = document.createElement('style');
    style.id = 'gg-style';
    style.textContent = CFG.css;
    (document.head || root).appendChild(style);
  }

  function norm(text) { return text.replace(/\s+/g, ' ').trim().toLowerCase(); }

  var phraseToRule = {};
  SEL.textRules.forEach(function (rule) {
    rule.phrases.forEach(function (p) { phraseToRule[p] = rule; });
  });

  function hide(el) { if (el && el !== document.body && el !== document.documentElement) el.setAttribute('data-gg-hidden', '1'); }

  function hideByRule(el, rule) {
    var box = el.closest(rule.container);
    if (!box && rule.climb > 0) {
      box = el;
      for (var i = 0; i < rule.climb && box.parentElement && box.parentElement !== document.body; i++) box = box.parentElement;
    }
    hide(box);
  }

  var caughtUpMarker = null;

  function scanText(root) {
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    var node;
    while ((node = walker.nextNode())) {
      var value = node.nodeValue;
      if (!value || value.length > 40) continue;
      var text = norm(value);
      if (!text) continue;
      var parent = node.parentElement;
      if (!parent) continue;
      var rule = phraseToRule[text];
      if (rule) { hideByRule(parent, rule); continue; }
      if (SEL.caughtUpPhrases.indexOf(text) !== -1) caughtUpMarker = parent;
    }
  }

  function isHomeFeed() { return location.pathname === '/'; }

  function scanPosts() {
    if (!isHomeFeed()) return;
    if (caughtUpMarker && !caughtUpMarker.isConnected) caughtUpMarker = null;
    var posts = document.querySelectorAll(SEL.post);
    for (var i = 0; i < posts.length; i++) {
      var post = posts[i];

      // Everything after "You're all caught up" is suggested content.
      if (caughtUpMarker &&
          (caughtUpMarker.compareDocumentPosition(post) & Node.DOCUMENT_POSITION_FOLLOWING) &&
          !post.contains(caughtUpMarker)) {
        hide(post);
        continue;
      }

      /* ---------- 4. reels mode: videos only ---------- */
      if (CFG.mode === 'REELS') {
        if (post.querySelector(SEL.reelMarkers)) {
          if (post.getAttribute('data-gg-hidden') === 'photo') post.removeAttribute('data-gg-hidden');
        } else if (!post.hasAttribute('data-gg-hidden')) {
          post.setAttribute('data-gg-hidden', 'photo');
        }
      }
    }
  }

  var scanQueued = false;
  var pendingRoots = [];
  var fullScan = true;

  function scheduleScan(full) {
    if (full) fullScan = true;
    if (scanQueued) return;
    scanQueued = true;
    setTimeout(runScan, 120);
  }

  function runScan() {
    scanQueued = false;
    installCss();
    if (!document.body) { scheduleScan(true); return; }
    try {
      if (fullScan) {
        scanText(document.body);
      } else {
        for (var i = 0; i < pendingRoots.length; i++) {
          if (pendingRoots[i].isConnected) scanText(pendingRoots[i]);
        }
      }
      scanPosts();
    } catch (e) {}
    pendingRoots = [];
    fullScan = false;
  }

  new MutationObserver(function (mutations) {
    for (var i = 0; i < mutations.length; i++) {
      var added = mutations[i].addedNodes;
      for (var j = 0; j < added.length; j++) {
        var n = added[j];
        if (n.nodeType === 1) pendingRoots.push(n);
        else if (n.nodeType === 3 && n.parentElement) pendingRoots.push(n.parentElement);
      }
    }
    if (pendingRoots.length > 400) { pendingRoots = []; fullScan = true; }
    scheduleScan(false);
  }).observe(document, { childList: true, subtree: true, characterData: false });

  installCss();
  document.addEventListener('DOMContentLoaded', function () { scheduleScan(true); });
  scheduleScan(true);
})();
