# Goodgram

A calm way to use Instagram on Android. Goodgram opens Instagram's own website inside a small
app and removes the parts built to keep you scrolling.

> Goodgram is an independent open-source project. It is not affiliated with, endorsed by or
> connected to Instagram or Meta.

## What it does

When you open the app it asks **"What are you here for?"**

| Choice | What you get |
| --- | --- |
| **Messages** | Only your chats. |
| **Feed** | Posts from people you follow, newest first. It ends at "You're all caught up". |
| **Reels** | A scrollable feed of videos, only from people you follow. |
| **Everything** | Instagram as usual (stories, upload, messages, search, profiles), minus reels and posts from accounts you don't follow. |

In every mode:

- No Explore page, no Reels tab, no suggested posts, no sponsored posts.
- Search still works: type a name, open the profile, follow, watch their posts and reels.
- A single reel does not roll into the next one.
- The "Use the app" strip is hidden.
- Everything else is Instagram as it is: stories, profiles, messages, posting, settings.
- On your own profile, Goodgram adds Edit profile, Following and Followers buttons, because
  Instagram's mobile site sometimes leaves that section out.

## What it does not do

- It does not block Instagram's tracking or change what Instagram can see. It hides the
  recommendation system from you; it does not turn it off.
- It does not use Instagram's private API and never sees your password. You log in on
  Instagram's own page.
- Matching is by English text for now, so in other languages some suggested content may show.

## Install

Open **https://freshlycutmelon.github.io/goodgram** on your Android phone and tap Download.
Open the downloaded file and allow installing from that source.

The same file is on the [Releases](../../releases) page.

## Build it yourself

You need JDK 17 and the Android SDK (platform 35).

```
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## When Instagram changes its website

Instagram changes its pages often, and something hidden may come back. Almost every fix is a
one-line change in [`app/src/main/assets/selectors.js`](app/src/main/assets/selectors.js).
Which pages each mode allows is defined in
[`Mode.kt`](app/src/main/java/app/goodgram/Mode.kt).

## Licence

MIT
