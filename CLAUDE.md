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

Pushing a tag `v*` makes GitHub Actions build and attach the APK to a release.

## How it works

- `StartActivity`: "What are you here for?" screen, opens `BrowserActivity` with a `Mode`.
- `Mode.kt`: DMS / FEED / REELS / ALL. Each mode has an ordered list of `Rule(pattern, redirect)`
  matched against path+query; first match wins, `redirect == null` means allowed. **Single source
  of truth for navigation**: used natively for full page loads and passed as JSON to the page
  script for in-page (pushState) navigation.
- `BrowserActivity`: WebView setup, injects one script at document start
  (`__GG_CONFIG` + `selectors.js` + `goodgram.js`), denies camera/mic/location, file picker for
  uploads, external links open in the system browser.
- `RequestBlocker`: small list of telemetry URLs answered with an empty 204. Toggle on the start
  screen. If a rule ever causes login or security prompts, delete the rule.
- `assets/selectors.js`: every phrase/selector used for hiding. **Edit this first when
  Instagram changes its markup.** Never match Instagram's class names (they are random).
- `assets/goodgram.css`: hiding by link address, per mode via `html[data-gg-mode]`.
- `assets/goodgram.js`: privacy overrides, navigation gate, text-based hiding, hiding everything
  after "You're all caught up", Reels-mode filter (feed posts without a `/reel/` link or
  `<video>` are hidden), and undoing a reel-to-reel change that wasn't caused by a tap.

## Things to know

- `/reels/...` is the algorithmic tab (blocked); `/reel/<id>/` is one reel (allowed);
  `/<user>/reels/` is a profile tab (allowed).
- Search on the mobile site is `/explore/search/`, so ALL mode allows that page only and
  redirects the rest of `/explore/`.
- The feed relies on `/?variant=following`. If Instagram drops that parameter, the text rules
  still hide suggested posts, but the order will be ranked.
- Text matching is English only.
- The selectors were written from knowledge of Instagram's mobile site, not yet tuned on a real
  phone. Expect to adjust `selectors.js` after the first real-device test.
- Writing Kotlin files through a shell heredoc mangles backslashes; use the Write tool.

## Planned, not built

- Reels as a pick-first grid instead of a stream (removes the "what's next" surprise).
- Tag modes (group followed accounts into "Gym time", "Intellect" and so on).
- Time budgets, hiding like counts, grayscale.
