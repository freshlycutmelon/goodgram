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
   * Visible text that marks something to hide.
   *   phrases   - exact text of the label (case-insensitive, compared after trimming)
   *   container - the closest ancestor matching this CSS selector is hidden
   *   climb     - if no such ancestor exists, hide the element this many parents up
   */
  textRules: [
    {
      // Suggested posts and "Suggested for you" account carousels inside the feed.
      phrases: ['suggested for you', 'suggested posts', 'suggested', 'suggested reels', 'recommended for you'],
      container: 'article',
      climb: 4,
    },
    {
      // Sponsored posts.
      phrases: ['sponsored', 'ad'],
      container: 'article',
      climb: 0,
    },
    {
      // "Open app" / "Use the app" banners.
      phrases: ['open app', 'use the app', 'get the app', 'open instagram', 'switch to the app'],
      container: '[role="dialog"], [role="banner"]',
      climb: 3,
    },
  ],

  /*
   * Text that marks the end of the following feed. Every post that comes after it
   * (Instagram fills the rest with suggested posts) is hidden.
   */
  caughtUpPhrases: ["you're all caught up", 'you’re all caught up', "you've seen all new posts", 'you’ve seen all new posts'],

  // One post in the feed.
  post: 'article',

  // How a feed post is recognised as a reel/video (used by Reels mode).
  reelMarkers: 'a[href*="/reel/"], video',

  // A single reel page.
  reelPath: /^\/reel\/([^/]+)/,
};
