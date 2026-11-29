/*
 * Goodgram selectors: THE ONE FILE TO EDIT WHEN INSTAGRAM CHANGES ITS WEBSITE.
 *
 * Instagram's class names are random and change often, so nothing here relies on them.
 * Everything is matched by link address, by visible text, or by element type.
 * If something distracting reappears, add its text or link here.
 * Text matching is English only for now.
 */
window.GG_SELECTORS = {

  /*
   * Visible text that marks a HOME FEED post to hide.
   * Only whole posts (the "post" selector below) in the home feed are ever hidden.
   * Nothing on profiles, search, messages or settings is touched: an earlier, wider
   * version of this rule removed the whole profile header.
   */
  feedPostPhrases: ['suggested for you', 'suggested posts', 'suggested', 'suggested reels',
    'recommended for you', 'sponsored', 'ad'],

  /*
   * A home feed post that shows one of these buttons comes from an account you do not
   * follow (Instagram only offers "Follow" on accounts you are not following yet).
   */
  notFollowedButtons: ['follow'],

  /*
   * Text that marks the end of the following feed. Every post that comes after it
   * (Instagram fills the rest with suggested posts) is hidden.
   */
  caughtUpPhrases: ["you're all caught up", 'you’re all caught up', "you've seen all new posts", 'you’ve seen all new posts'],

  // One post in the feed.
  post: 'article',

  // How a feed post is recognised as a reel/video (used by Reels mode).
  reelMarkers: 'a[href*="/reel/"], video',

  // The thin "Use the app" strip Instagram shows above the bottom bar.
  // Only a full-width strip no taller than appBannerMaxHeight pixels is ever hidden.
  appBannerPhrases: ['use the app', 'open app', 'open the app', 'get the app'],
  appBannerMaxHeight: 80,

  // Buttons added to your own profile when Instagram's site leaves its header out.
  // {profile} is replaced with the profile's address, for example /yourname/
  ownProfileLinks: [
    { label: 'Edit profile', href: '/accounts/edit/' },
    { label: 'Following', href: '{profile}following/' },
    { label: 'Followers', href: '{profile}followers/' },
  ],

  // A single reel page (/reels/<id>/ is the same reel shown while swiping).
  reelPath: /^\/reels?\/([^/]+)/,

  // Inside a tag, a reel's maker is found by a profile link like /name/ next to the video.
  // These one-part addresses are pages, not people.
  profilePath: /^\/([A-Za-z0-9._]{1,30})\/$/,
  notProfiles: ['reels', 'reel', 'explore', 'direct', 'accounts', 'stories', 'p', 'tv'],
};
