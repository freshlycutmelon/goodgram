# Goodgram

Android app (Kotlin, no frameworks) that shows instagram.com in a WebView and removes
algorithmic content. Published as open source, so it must stay ban-safe: **never call
Instagram's private API, never automate actions, never touch credentials.** It only hides
things and blocks navigation on Instagram's own website.

The owner is not a programmer. Explain changes in plain words.

## Build and install

Build tools live outside the repo: JDK 17 (`C:\Program Files\Eclipse Adoptium\jdk-17*`) and the
Android SDK (`%LOCALAPPDATA%\Android\Sdk`, path in the untracked `local.properties`).

```
# Git Bash
export JAVA_HOME=$(ls -d "/c/Program Files/Eclipse Adoptium"/jdk-17* | head -1)
./gradlew assembleDebug            # -> app/build/outputs/apk/debug/app-debug.apk
"$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" install -r app/build/outputs/apk/debug/app-debug.apk
```

Releases are built on this PC and uploaded with `gh release create` (see Publishing).

## How it works

- `StartActivity`: "What are you here for?" screen, opens `BrowserActivity` with a `Mode`, and
  lists the user's tags below the modes (plus "Add a tag").
- `Mode.kt`: DMS / FEED / REELS / ALL / TAG. Each builds a `Gate`: an ordered list of
  `Rule(pattern, redirect)` matched against path+query; first match wins, `redirect == null` means
  allowed. **Single source of truth for navigation**: used natively for full page loads and passed
  as JSON to the page script for in-page (pushState) navigation.
- `Tag.kt`: a tag = name + hand-picked usernames + optional topic search words, saved on the phone
  (`TagStore`, SharedPreferences). `Tag.gate()` allows only those people's pages and stories,
  single posts/reels, and (topic on) Instagram's keyword search page
  `/explore/search/keyword/?q=...` and `/explore/tags/`. Everything else goes back to the tag's
  first page. `BrowserActivity` shows a row of buttons (one per person = their `/<user>/reels/`
  tab, one 🔎 for the topic). `TagEditActivity` is the add/edit screen.
- `Account.kt`: several Instagram logins (built 2026-11-29). Each account is a separate
  WebView profile (`ProfileStore`, `WebViewCompat.setProfile`, own cookies and site data); the
  first account (empty id) is the default storage, so an existing login is kept. The start
  screen shows one button per account (tap = switch, hold = rename/remove) and passes the
  chosen account to `BrowserActivity`, which must call `setProfile` before anything else on a
  new WebView and use that profile's `CookieManager`. Needs `WebViewFeature.MULTI_PROFILE`;
  without it the account row is hidden. A removed account's profile can only be deleted when
  it is not loaded, so `AccountStore.finishRemovals` retries at the next app start. Tags are
  shared by all accounts. The user logs in on Instagram's own page; the app never handles
  credentials. On the phone: the row shows, adding an account works, and the new account
  opened Instagram logged out. Not checked by me: that Account 1 stays logged in after
  switching back, rename, and remove.
- `BrowserActivity`: WebView setup, injects one script at document start
  (`__GG_CONFIG` + `selectors.js` + `goodgram.js`), file picker for uploads, external links open
  in the system browser.
- `assets/selectors.js`: every phrase/selector used for hiding. **Edit this first when
  Instagram changes its markup.** Never match Instagram's class names (they are random).
- `assets/goodgram.css`: hiding by link address, per mode via `html[data-gg-mode]`.
- `assets/goodgram.js`: navigation gate, hiding suggested/sponsored posts in the home feed and
  everything after "You're all caught up", Reels-mode filter (feed posts without a `/reel/` link
  or `<video>` are hidden), undoing a reel-to-reel change that wasn't caused by a tap, Goodgram's
  own swipe between reels (see Swiping below), and the own-profile button row.

## Owner's direction (decided 2026-11-29)

Keep Instagram as it is. Only remove the Reels icon/tab and content from accounts the owner
does not follow. **No tracker blocking and no privacy overrides** (both were built, then removed
at the owner's request). Hiding must be narrow: only whole `article` posts in the home feed.
A wider text rule once looked like it broke the profile page; do not bring wide rules back.

Tags (decided 2026-11-29, public for everyone): inside a tag you see only the people you picked,
followed or not. A per-tag switch "Also show reels from people I don't follow" opens Instagram's
search for chosen words, so Instagram picks those reels. That is opt-in per tag.

Swiping (decided 2026-11-29): the owner wants to scroll from reel to reel in every mode, but
never into strangers' reels. Instagram's website has no such scrolling (one reel per page; the
only stream is the blocked `/reels/` tab), so `goodgram.js` does it: while you are on a grid or
feed it keeps the list of reel/post links seen there (`localStorage` key `gg-list`, hidden
posts left out), and on a reel/post page a swipe up/down that starts on the video or photo
opens the next/previous one from that list with `location.replace` (a full page load, so Back
returns to the grid). A first attempt that only lifted the single-reel lock inside tags did
nothing on the phone and was removed. Checked on the phone in a topic grid: up, down and Back
all work.

Tried and dropped (2026-11-29): opening topic-tag reels in Instagram's own full-screen viewer,
`/reels/<id>/`. It scrolls smoothly but is Instagram's general stream: on the phone 3 of 4
swipes were unrelated strangers and 1 was an ad (the owner got chess and cybersecurity reels in
a fitness tag). The owner chose the list swipe for topic tags too. `/reels/` is blocked
everywhere again; do not bring the viewer back.

Preloading (2026-11-29, second version, checked on the phone): `BrowserActivity` keeps a
second WebView ("spare", `View.INVISIBLE`) behind the visible one. The page script talks to the
app through `window.GGNative` (`isFront`, `preload`, `advance`). One second after a reel opens
(`preloadDelay`), the script asks the app to load the next reel of the list in the spare, with
`#gg-preload` on the address; that page is "held" (no hint, no preload request, no sound
click). On a swipe up, `advance` makes the spare visible and in front, calls `__ggActivate`
on it (restart the video from 0, apply the sound choice, ask for the next preload) and loads
`about:blank` in the old one so it cannot keep playing. Swipe down, or a next reel that is not
preloaded, still uses `location.replace`. `preload` only accepts single reel/post addresses
the gate allows. Because the two WebViews must share them, the list (`gg-list`) and the sound
choice (`gg-sound`, stamped with the app-start time so it is forgotten on restart) live in
`localStorage`. Back after a swap reloads the grid the list came from.
Known: the held page still counts as visible to Chromium, so its video plays muted while it
waits (some extra data and battery). Do not "fix" that by pausing it from the script: the
first version did (a 150 ms pause/mute loop plus keeping the old page alive) and on the
owner's phone that gave no swiping back, muted reels and stuck playback. That version was
published untested; **never publish swipe changes without running them on the phone.**
Phone test: 8 swipes up (each shown within 1 s, sound on, from the start), 3 quick swipes,
3 down, up again, Back to grid, Back to start screen.

Swipe details, checked on the phone in a topic tag (2026-11-29): a swipe that starts on the
video or photo always counts; one that starts elsewhere counts only when the page has less
than `swipeRoom` px left to scroll that way (short videos leave most of the screen empty, and
swipes there were being ignored). Sound: every reel is a fresh page and Instagram starts it
muted, so `goodgram.js` remembers the user's last tap on Instagram's sound button
(key `gg-sound`) and clicks that same button on the next reel. This only
changes local playback; it is not an Instagram action. Up, down, Back and sound carrying over
all worked across 6 reels.

## Things to know

- `/reels/...` is the algorithmic tab (blocked); `/reel/<id>/` is one reel (allowed);
  `/<user>/reels/` is a profile tab (allowed). Instagram may also write one reel or post as
  `/<user>/reel/<id>/` or `/<user>/p/<id>/`; the rules and patterns accept both forms.
- Search on the mobile site is `/explore/search/`, so ALL mode allows that page only and
  redirects the rest of `/explore/`.
- ALL (Everything) mode uses Instagram's normal home page `/`. Do not force
  `?variant=following` there: that view has no upload (+) button, which the owner needs as a
  creator. Not-followed content is removed instead by hiding feed posts that show a "Follow"
  button or a Suggested/Sponsored/Ad label (verified on the phone: both rules fired).
- FEED and REELS modes still use `/?variant=following`. If Instagram drops that parameter, the text rules
  still hide suggested posts, but the order will be ranked.
- Text matching is English only.
- Instagram's mobile site does not render the header (photo, counts, bio, Edit profile) on the
  owner's own profile. This happens with all Goodgram code disabled, so it is Instagram's side
  (`PolarisProfilePageViewInsightsQuery` returns a server error). `goodgram.js` adds a row of
  buttons (Edit profile / Following / Followers) when that header is missing. Other profiles
  render normally.
- Tested on a real phone: start screen, login, Everything mode, search, own-profile buttons,
  upload button present, suggested and ad posts hidden in the home feed.
  Not yet checked: "all caught up" cut-off, Feed mode, Reels mode filter, single-reel lock,
  actually posting a photo or reel through the upload button, people buttons in tags, and
  swiping in Feed/Reels/Everything. Tags with a topic (`/explore/search/keyword/?q=`) do work.
- To look inside the page with the release-signed app on the owner's phone (keeps the login):
  temporarily add `WebView.setWebContentsDebuggingEnabled(true)`, build release, `adb install -r`,
  then forward the devtools socket as below. Remove the line before committing.
- Debugging on the phone: the debug build's WebView can be inspected over USB with
  `adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>` and the DevTools protocol.
- Writing Kotlin files through a shell heredoc mangles backslashes; use the Write tool.

## Publishing

- Download page: `docs/index.html`, served by GitHub Pages from `/docs` on `main`. The support
  button reads `UPI_ID` at the top of its script; while empty it shows "coming soon".
- Releases are signed with a keystore kept outside the repo, in the `.goodgram` folder of the
  owner's Windows user folder (`goodgram-release.jks`, password in the file beside it). Losing
  that key means existing installs can no longer be updated.
- There is one public release, `v0.1.0`, and the download page always links to the latest
  release's `goodgram.apk`. The owner wants that single link, not a new version per update.
- Release steps (decided 2026-11-29): **test first, then replace.**
  1. Set the four `GOODGRAM_KEYSTORE*` / `GOODGRAM_KEY_*` environment variables (alias `goodgram`,
     both passwords are the one in the password file) and run `./gradlew assembleRelease`.
  2. Copy the APK to `goodgram.apk` and upload it as a test download:
     `gh release create test goodgram.apk --prerelease` (or `gh release upload test goodgram.apk --clobber`).
     The public link ignores pre-releases. Give the owner the test link.
  3. Only after the owner has tested it on the phone and approved: `gh release upload v0.1.0
     goodgram.apk --clobber`, then `gh release delete test --cleanup-tag`.
  Same signing key and same `versionCode` reinstall fine over an existing install.
- `tools/release-workflow.yml` is a ready GitHub Actions build. It is not active: the GitHub
  login on this PC lacks the `workflow` permission needed to push files under
  `.github/workflows/`. To use it, run `gh auth refresh -s workflow`, move the file there and add
  the keystore as secrets.
- The "Use the app" strip rule (`hideAppBanner`) was written without the phone available and is
  not yet verified on a device.

## Planned, not built

- "Add to tag" button on a profile page, so usernames don't have to be typed.
- Time budgets, hiding like counts, grayscale.
