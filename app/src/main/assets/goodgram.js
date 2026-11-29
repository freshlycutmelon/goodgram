/*
 * Goodgram page script. Injected into instagram.com before the page's own scripts.
 * Needs window.__GG_CONFIG (from BrowserActivity) and window.GG_SELECTORS (selectors.js).
 *
 * Instagram is left as it is, except:
 *   1. gate:    in-page navigation can't reach the Reels tab or Explore (rules come from Mode.kt)
 *   2. hide:    suggested/sponsored posts in the home feed, and everything after "all caught up"
 *   3. reels:   Reels mode shows only videos; a single reel can't roll into the next one
 *               (inside a tag swiping is allowed, limited to the tag's people unless the
 *               tag has topic reels switched on)
 *   4. profile: adds Edit profile / Following / Followers buttons when Instagram's site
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

    // A reel that changes to a different reel without a tap is auto-advance/swipe.
    var was = previous.match(SEL.reelPath);
    var is = location.pathname.match(SEL.reelPath);
    if (was && is && was[1] !== is[1] && Date.now() - lastClick > 1200) {
      if (CFG.mode === 'TAG') {
        // Tags allow swiping. With topic reels switched on, Instagram picks the next reel by
        // the owner's choice; otherwise a reel by someone outside the tag is sent back.
        if (!CFG.tagTopic) checkReelAuthor(url, previous);
      } else {
        lastUrl = previous;
        go(previous);
        return;
      }
    }
    scheduleScan(true);
  }

  /* ---------- tags: who made the reel on screen ---------- */

  // The username of the reel in the middle of the screen, or null if it can't be told.
  // Starts at the video nearest the centre and looks for a profile link inside that one
  // reel's box (never wider than about one screen, so the bottom bar isn't reached).
  function reelAuthorOnScreen() {
    var videos = document.querySelectorAll('video');
    var mid = window.innerHeight / 2, best = null, bestDist = Infinity;
    for (var i = 0; i < videos.length; i++) {
      var r = videos[i].getBoundingClientRect();
      if (r.height === 0) continue;
      var d = Math.abs((r.top + r.bottom) / 2 - mid);
      if (d < bestDist) { bestDist = d; best = videos[i]; }
    }
    var el = best;
    while (el && el !== document.body) {
      if (el.getBoundingClientRect().height > window.innerHeight * 1.2) break;
      var links = el.querySelectorAll('a[href]');
      for (var j = 0; j < links.length; j++) {
        var m = links[j].getAttribute('href').match(SEL.profilePath);
        if (m && SEL.notProfiles.indexOf(m[1]) === -1) return m[1].toLowerCase();
      }
      el = el.parentElement;
    }
    return null;
  }

  function checkReelAuthor(url, fallback) {
    var tries = 0;
    (function attempt() {
      if (location.pathname + location.search !== url) return; // already swiped on
      var author = reelAuthorOnScreen();
      if (author) {
        if ((CFG.tagPeople || []).indexOf(author) === -1) { lastUrl = fallback; go(fallback); }
        return;
      }
      if (++tries < 5) setTimeout(attempt, 600);
    })();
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

  /* ---------- 4. own profile buttons ---------- */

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
