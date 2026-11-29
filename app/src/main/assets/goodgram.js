/*
 * Goodgram page script. Injected into instagram.com before the page's own scripts.
 * Needs window.__GG_CONFIG (from BrowserActivity) and window.GG_SELECTORS (selectors.js).
 *
 * Instagram is left as it is, except:
 *   1. gate:    in-page navigation can't reach the Reels tab or Explore (rules come from Mode.kt)
 *   2. hide:    suggested/sponsored posts in the home feed, and everything after "all caught up"
 *   3. reels:   Reels mode shows only videos; a single reel can't roll into the next one
 *   4. swipe:   on a reel or post, swipe up/down to move through the list it was opened from
 *   5. profile: adds Edit profile / Following / Followers buttons when Instagram's site
 *               leaves the header off your own profile
 *
 * Nothing here blocks Instagram's own requests or changes what the page can read.
 */
(function () {
  'use strict';
  if (window.__GG_LOADED) return;
  window.__GG_LOADED = true;
  if (window.top !== window) return; // main page only

  var CFG = window.__GG_CONFIG || { mode: 'ALL', home: '/', rules: [], css: '' };
  var SEL = window.GG_SELECTORS;
  var RULES = CFG.rules.map(function (r) { return { re: new RegExp(r.pattern), redirect: r.redirect }; });

  /* ---------- 1. gate ---------- */

  function redirectFor(pathAndQuery) {
    for (var i = 0; i < RULES.length; i++) {
      if (RULES[i].re.test(pathAndQuery)) return RULES[i].redirect;
    }
    return null;
  }

  var lastUrl = location.pathname + location.search;
  var lastClick = 0;
  var redirects = []; // timestamps, to stop a redirect loop if Instagram fights back

  document.addEventListener('click', function (e) {
    lastClick = Date.now();
    try { onItemPageClick(e.target); rememberSound(e.target); } catch (err) {}
  }, true);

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

    // A reel that changes to a different reel without a tap is Instagram's auto-advance: undo it.
    // (Goodgram's own swipe, below, counts as a tap.)
    var was = previous.match(SEL.reelPath);
    var is = location.pathname.match(SEL.reelPath);
    if (was && is && was[1] !== is[1] && Date.now() - lastClick > 1200) {
      lastUrl = previous;
      go(previous);
      return;
    }
    scheduleScan(true);
  }

  /* ---------- 4. swipe: scroll through the list a reel or post was opened from ---------- */

  // Instagram's website shows one reel per page with no way to swipe to the next. Goodgram
  // remembers the reels and posts listed on the page you came from (a profile grid, your feed,
  // a tag's search grid, a chat) and a swipe up or down on the picture opens the next or
  // previous one from that list. Nothing outside that list is ever opened.

  // To make the swipe feel instant, the app opens the next reel's page ahead of time in a
  // second, invisible WebView (window.GGNative, see BrowserActivity). That page is "held":
  // it does nothing of its own until the swipe that shows it.
  var NATIVE = window.GGNative;
  var held = false;
  if (location.hash === SEL.preloadMark) {
    try { held = !!NATIVE && !NATIVE.isFront(); } catch (e) {}
    try { history.replaceState(history.state, '', location.pathname + location.search); } catch (e) {}
  }

  // Called by the app when a swipe brings this page on screen.
  window.__ggActivate = function () {
    held = false;
    announced = '';
    soundDoneFor = '';
    // The reel has been playing silently while it waited: start it from the beginning.
    try {
      var videos = document.querySelectorAll('video');
      for (var i = 0; i < videos.length; i++) {
        if (videos[i].getBoundingClientRect().height < 150) continue;
        videos[i].currentTime = 0;
        if (videos[i].paused) { var p = videos[i].play(); if (p && p.catch) p.catch(function () {}); }
        break;
      }
    } catch (e) {}
    try { announcePosition(); applySound(); } catch (e) {}
  };

  // Kept in localStorage (not sessionStorage) because both WebViews must see the same list.
  var LIST_KEY = 'gg-list';
  var listStore; // { page: where the list was collected, items: [paths] }

  function itemId(path) { var m = path && path.match(SEL.itemPath); return m ? m[1] : null; }

  function pathOf(link) { return link.host === location.host ? link.pathname : null; }

  function getStore() {
    if (listStore === undefined) {
      try { listStore = JSON.parse(localStorage.getItem(LIST_KEY)); } catch (e) { listStore = null; }
      if (!listStore || !listStore.items) listStore = null;
    }
    return listStore;
  }

  function setStore(store) {
    listStore = store;
    try { localStorage.setItem(LIST_KEY, JSON.stringify(store)); } catch (e) {}
  }

  // Adds this page's reels and posts to the list, in the order they were first seen.
  // fresh = start a new list. Posts Goodgram has hidden are left out.
  function collectItems(fresh) {
    var links = document.querySelectorAll(SEL.itemLinks);
    if (!links.length) return;
    var store = getStore();
    var here = location.pathname + location.search;
    var changed = false;
    if (fresh || !store || store.page !== here) {
      store = { page: here, items: [] };
      changed = true;
    }
    var seen = {}, drop = {};
    store.items.forEach(function (p) { seen[itemId(p)] = true; });
    for (var i = 0; i < links.length; i++) {
      var path = pathOf(links[i]);
      var id = itemId(path);
      if (!id) continue;
      if (links[i].closest('[data-gg-hidden]')) { if (seen[id]) drop[id] = true; continue; }
      if (seen[id]) continue;
      seen[id] = true;
      store.items.push(path);
      changed = true;
    }
    var before = store.items.length;
    store.items = store.items.filter(function (p) { return !drop[itemId(p)]; }).slice(-400);
    if (!store.items.length) return; // nothing usable here: keep the list we had
    if (changed || store.items.length !== before) setStore(store);
  }

  function indexInList(store, id) {
    if (!store || !id) return -1;
    for (var i = 0; i < store.items.length; i++) if (itemId(store.items[i]) === id) return i;
    return -1;
  }

  // On a reel/post page, tapping a link to another one that isn't in the current list
  // (for example "more from this account") starts a new list from this page.
  function onItemPageClick(target) {
    if (!itemId(location.pathname)) return;
    var link = target && target.closest ? target.closest('a[href]') : null;
    var id = link ? itemId(pathOf(link)) : null;
    if (id && indexInList(getStore(), id) === -1) collectItems(true);
  }

  var noteTimer = 0;
  function note(text) {
    var el = document.getElementById('gg-note');
    if (!el) {
      el = document.createElement('div');
      el.id = 'gg-note';
      el.style.cssText = 'position:fixed;top:12px;left:50%;transform:translateX(-50%);z-index:2147483647;' +
        'padding:6px 14px;border-radius:16px;background:rgba(0,0,0,0.72);color:#fff;font-size:13px;' +
        'font-family:sans-serif;pointer-events:none;white-space:nowrap;';
      (document.body || document.documentElement).appendChild(el);
    }
    el.textContent = text;
    clearTimeout(noteTimer);
    noteTimer = setTimeout(function () { el.remove(); }, 2400);
  }

  // The reel or photo itself. Swipes that start anywhere else (caption, comments) just scroll.
  function onMedia(x, y) {
    var media = document.querySelectorAll(SEL.swipeMedia);
    for (var i = 0; i < media.length; i++) {
      var r = media[i].getBoundingClientRect();
      if (r.width < window.innerWidth * 0.6 || r.height < 150) continue;
      if (x >= r.left && x <= r.right && y >= r.top && y <= r.bottom) return true;
    }
    return false;
  }

  function step(direction) {
    var store = getStore();
    var i = indexInList(store, itemId(location.pathname));
    if (i === -1) return;
    var next = store.items[i + direction];
    if (!next) { note(direction > 0 ? SEL.swipeEnd : SEL.swipeStart); return; }
    lastClick = Date.now();
    // If the app already opened the next reel ahead of time, it just switches to it.
    if (direction > 0 && NATIVE) { try { if (NATIVE.advance(next)) return; } catch (e) {} }
    note((i + direction + 1) + ' / ' + store.items.length);
    location.replace(next); // replace, so Back returns to the grid, not through every reel
  }

  var swipeStart = null;
  document.addEventListener('touchstart', function (e) {
    swipeStart = null;
    if (e.touches.length !== 1 || indexInList(getStore(), itemId(location.pathname)) === -1) return;
    var t = e.touches[0];
    // A swipe that starts on the reel or photo always counts. One that starts elsewhere
    // (below a short video, say) counts only when the page has no room left to scroll that
    // way, so reading a long caption still scrolls normally.
    var scroller = document.scrollingElement || document.documentElement;
    var top = scroller.scrollTop || 0;
    var below = (scroller.scrollHeight || 0) - window.innerHeight - top;
    swipeStart = {
      x: t.clientX, y: t.clientY, at: Date.now(),
      onMedia: onMedia(t.clientX, t.clientY), roomUp: top, roomDown: below
    };
  }, { capture: true, passive: true });

  document.addEventListener('touchend', function (e) {
    var from = swipeStart;
    swipeStart = null;
    if (!from || !e.changedTouches.length) return;
    var t = e.changedTouches[0];
    var dy = from.y - t.clientY, dx = from.x - t.clientX;
    if (Math.abs(dy) < 70 || Math.abs(dy) < Math.abs(dx) * 1.5 || Date.now() - from.at > 800) return;
    if (!from.onMedia && (dy > 0 ? from.roomDown : from.roomUp) > SEL.swipeRoom) return;
    step(dy > 0 ? 1 : -1);
  }, { capture: true, passive: true });

  // Sound. Every reel is a fresh page, and Instagram starts each one muted. Goodgram remembers
  // whether you last turned sound on or off (until the app is restarted) and presses Instagram's
  // own sound button for you on the next reel, so you only have to do it once.
  var SOUND_KEY = 'gg-sound';

  function soundButton(muted) {
    var icon = document.querySelector(muted ? SEL.soundOffIcon : SEL.soundOnIcon);
    return icon && icon.closest ? icon.closest('button, [role="button"]') : null;
  }

  var applyingSound = false;
  function rememberSound(target) {
    if (applyingSound || !itemId(location.pathname)) return;
    var button = target && target.closest ? target.closest('button, [role="button"]') : null;
    if (!button || !button.querySelector || !button.querySelector(SEL.soundOffIcon + ',' + SEL.soundOnIcon)) return;
    setTimeout(function () {
      var on = !!document.querySelector(SEL.soundOnIcon);
      try { localStorage.setItem(SOUND_KEY, (on ? 'on' : 'off') + ':' + CFG.session); } catch (e) {}
    }, 400);
  }

  var soundDoneFor = '';
  function applySound() {
    var path = location.pathname;
    if (held || soundDoneFor === path) return;
    var want = null;
    try { want = localStorage.getItem(SOUND_KEY); } catch (e) {}
    if (want !== 'on:' + CFG.session) { soundDoneFor = path; return; }
    var button = soundButton(true);
    if (!button) return; // the player is not there yet; the next scan tries again
    soundDoneFor = path;
    applyingSound = true;
    try { button.click(); } catch (e) {}
    applyingSound = false;
  }

  // Says "3 / 12" once when a reel from a list opens.
  var announced = '';
  function announcePosition() {
    var path = location.pathname;
    if (held || announced === path) return;
    var store = getStore();
    var i = indexInList(store, itemId(path));
    if (i === -1 || !document.body) return;
    announced = path;
    note((i + 1) + ' / ' + store.items.length + SEL.swipeHint);

    // Ask the app to open the next reel ahead of time, once this one has had a moment to load.
    var next = store.items[i + 1];
    if (next && NATIVE) {
      setTimeout(function () {
        if (held || location.pathname !== path) return;
        try { NATIVE.preload(next, store.page); } catch (e) {}
      }, SEL.preloadDelay);
    }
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
  setInterval(function () {
    try { onUrlChange(); ownProfileBar(); } catch (e) {}
  }, 500);

  // The very first page (full load) is already checked natively, but check again in case
  // this script is running without the native gate.
  var first = redirectFor(lastUrl);
  if (first && first !== lastUrl) { go(first); return; }

  /* ---------- 2. hide ---------- */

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

  function hide(el) { if (el) el.setAttribute('data-gg-hidden', '1'); }

  function isHomeFeed() { return location.pathname === '/'; }

  var caughtUpMarker = null;

  // Only the home feed is ever modified, and only whole posts inside it.
  function scanText(root) {
    if (!isHomeFeed()) return;
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    var node;
    while ((node = walker.nextNode())) {
      var value = node.nodeValue;
      if (!value || value.length > 40) continue;
      var text = norm(value);
      if (!text) continue;
      var parent = node.parentElement;
      if (!parent) continue;
      if (SEL.feedPostPhrases.indexOf(text) !== -1) { hide(parent.closest(SEL.post)); continue; }
      if (SEL.caughtUpPhrases.indexOf(text) !== -1) caughtUpMarker = parent;
    }
  }

  function hasFollowButton(post) {
    var buttons = post.querySelectorAll('button, [role="button"]');
    for (var i = 0; i < buttons.length; i++) {
      var label = buttons[i].textContent;
      if (label && label.length < 20 && SEL.notFollowedButtons.indexOf(norm(label)) !== -1) return true;
    }
    return false;
  }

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

      // A "Follow" button on a feed post means it is from an account you don't follow.
      if (!post.hasAttribute('data-gg-hidden') && hasFollowButton(post)) { hide(post); continue; }

      /* ---------- 3. reels mode: videos only ---------- */
      if (CFG.mode === 'REELS') {
        if (post.querySelector(SEL.reelMarkers)) {
          if (post.getAttribute('data-gg-hidden') === 'photo') post.removeAttribute('data-gg-hidden');
        } else if (!post.hasAttribute('data-gg-hidden')) {
          post.setAttribute('data-gg-hidden', 'photo');
        }
      }
    }
  }

  /* ---------- 5. own profile buttons ---------- */

  // Instagram's mobile site sometimes renders your own profile without its header
  // (photo, counts, bio, Edit profile). The pages behind it still work, so link to them.
  var ownSeenAt = 0;
  var ownSeenPath = '';

  function ownProfileBar() {
    var bar = document.getElementById('gg-own-bar');
    var path = location.pathname;
    var isProfile = /^\/[^\/]+\/$/.test(path);
    // The "saved" tab only exists on your own profile.
    var isOwn = isProfile && document.querySelector('a[href="' + path + 'saved/"]');
    if (!isOwn) { if (bar) bar.remove(); ownSeenAt = 0; return; }

    // If Instagram did render the header, it has its own following link: do nothing.
    var real = document.querySelectorAll('a[href="' + path + 'following/"]:not([data-gg])');
    if (real.length) { if (bar) bar.remove(); return; }

    // Give the page a moment to finish before deciding the header is missing.
    if (ownSeenPath !== path) { ownSeenPath = path; ownSeenAt = Date.now(); }
    if (Date.now() - ownSeenAt < 2500) return;
    if (bar && bar.isConnected && bar.getAttribute('data-path') === path) return;
    if (bar) bar.remove();

    var main = document.querySelector('main');
    if (!main) return;
    bar = document.createElement('div');
    bar.id = 'gg-own-bar';
    bar.setAttribute('data-path', path);
    bar.style.cssText = 'display:flex;gap:8px;padding:12px 16px;';
    SEL.ownProfileLinks.forEach(function (item) {
      var a = document.createElement('a');
      a.setAttribute('data-gg', '1');
      a.href = item.href.replace('{profile}', path);
      a.textContent = item.label;
      a.style.cssText = 'flex:1;text-align:center;padding:9px 4px;border-radius:8px;font-size:14px;' +
        'font-weight:600;text-decoration:none;color:inherit;background:rgba(128,128,128,0.22);';
      bar.appendChild(a);
    });
    main.insertBefore(bar, main.firstChild);
  }

  /* ---------- "Use the app" strip ---------- */

  // Hides the strip by climbing from its label to the largest ancestor that is still a thin,
  // full-width row. The height limit means it can never remove a real section of the page.
  function hideAppBanner() {
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    var node;
    while ((node = walker.nextNode())) {
      var value = node.nodeValue;
      if (!value || value.length > 20) continue;
      if (SEL.appBannerPhrases.indexOf(norm(value)) === -1) continue;
      var el = node.parentElement;
      var best = null;
      while (el && el !== document.body) {
        var rect = el.getBoundingClientRect();
        if (rect.height > SEL.appBannerMaxHeight) break;
        if (rect.height > 0 && rect.width >= window.innerWidth * 0.9) best = el;
        el = el.parentElement;
      }
      if (best) hide(best);
    }
  }

  /* ---------- scanning ---------- */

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
      hideAppBanner();
      if (itemId(location.pathname)) { announcePosition(); applySound(); } else collectItems(false);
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
