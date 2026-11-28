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

- `StartActivity`: "What are you here for?" screen, opens `BrowserActivity` with a `Mode`.
- `Mode.kt`: DMS / FEED / REELS / ALL. Each mode has an ordered list of `Rule(pattern, redirect)`
  matched against path+query; first match wins, `redirect == null` means allowed. **Single source
  of truth for navigation**: used natively for full page loads and passed as JSON to the page
  script for in-page (pushState) navigation.
- `BrowserActivity`: WebView setup, injects one script at document start
  (`__GG_CONFIG` + `selectors.js` + `goodgram.js`), file picker for uploads, external links open
  in the system browser.
- `assets/selectors.js`: every phrase/selector used for hiding. **Edit this first when
  Instagram changes its markup.** Never match Instagram's class names (they are random).
- `assets/goodgram.css`: hiding by link address, per mode via `html[data-gg-mode]`.
- `assets/goodgram.js`: navigation gate, hiding suggested/sponsored posts in the home feed and
  everything after "You're all caught up", Reels-mode filter (feed posts without a `/reel/` link
  or `<video>` are hidden), undoing a reel-to-reel change that wasn't caused by a tap, and the
  own-profile button row.

## Owner's direction (decided 2026-11-29)

Keep Instagram as it is. Only remove the Reels icon/tab and content from accounts the owner
does not follow. **No tracker blocking and no privacy overrides** (both were built, then removed
at the owner's request). Hiding must be narrow: only whole `article` posts in the home feed.
A wider text rule once looked like it broke the profile page; do not bring wide rules back.

## Things to know

- `/reels/...` is the algorithmic tab (blocked); `/reel/<id>/` is one reel (allowed);
  `/<user>/reels/` is a profile tab (allowed).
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
  actually posting a photo or reel through the upload button.
- Debugging on the phone: the debug build's WebView can be inspected over USB with
  `adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>` and the DevTools protocol.
- Writing Kotlin files through a shell heredoc mangles backslashes; use the Write tool.

## Publishing

- Download page: `docs/index.html`, served by GitHub Pages from `/docs` on `main`. The support
  button reads `UPI_ID` at the top of its script; while empty it shows "coming soon".
- Releases are signed with a keystore kept outside the repo, in the `.goodgram` folder of the
  owner's Windows user folder (`goodgram-release.jks`, password in the file beside it). Losing
  that key means existing installs can no longer be updated.
- Release steps: bump `versionCode`/`versionName` in `app/build.gradle.kts`, set the four
  `GOODGRAM_KEYSTORE*` / `GOODGRAM_KEY_*` environment variables, run `./gradlew assembleRelease`,
  copy the APK to `goodgram.apk`, then `gh release create vX.Y.Z goodgram.apk`. The download
  page always links to the latest release's `goodgram.apk`.
- `tools/release-workflow.yml` is a ready GitHub Actions build. It is not active: the GitHub
  login on this PC lacks the `workflow` permission needed to push files under
  `.github/workflows/`. To use it, run `gh auth refresh -s workflow`, move the file there and add
  the keystore as secrets.
- The "Use the app" strip rule (`hideAppBanner`) was written without the phone available and is
  not yet verified on a device.

## Planned, not built

- Reels as a pick-first grid instead of a stream (removes the "what's next" surprise).
- Tag modes (group followed accounts into "Gym time", "Intellect" and so on).
- Time budgets, hiding like counts, grayscale.
