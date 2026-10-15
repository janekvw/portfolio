# Responsive design and accessibility

The public site uses the same content and routes on every screen. CSS changes
the layout according to available width, so tablet rotation and desktop zoom
also benefit. It does not identify devices from user-agent strings.

## Layout choices

- Up to 1023 CSS pixels: a labelled Menu button opens navigation and the
  language/theme controls in a floating panel below a fixed top bar. The panel
  scrolls independently; the logo and menu button stay outside its scroll area.
  Its maximum height uses the stable small viewport height (`svh`) so hiding
  the mobile browser toolbar does not resize the menu while scrolling.
  `header-viewport.js` also follows `VisualViewport.offsetTop` on scroll/resize.
  This keeps the bar at the visible top when browser chrome moves the visual
  viewport inside the layout viewport. Menu height is capped by the visible
  viewport height, including when the onscreen keyboard opens. CSS fallbacks
  remain available in browsers without this API.
  The mobile top bar uses an opaque background without a backdrop blur to avoid
  compositing artifacts when a browser repaints fixed content during scrolling.
  Links remain ordinary links, not ARIA menu items.
  The button exposes its expanded state and controlled regions. Escape closes
  the disclosure and returns focus to the button; selecting a link, clicking
  outside, or tabbing outside closes it too. Touch-generated focus changes do
  not toggle the disclosure. Hidden controls are
  removed from keyboard navigation by `display: none`.
  Toggle and outside dismissal both use click events; toggle clicks stop
  propagation. Icons stay mounted, child elements do not intercept pointer hits,
  and the label cannot become selected during rapid repeated taps.
- Up to 768 pixels: the homepage stacks, the illustration is smaller, headings
  scale down, actions stack, and cards and reading areas have comfortable gutters.
  Tablet project/journal lists retain Bulma's two-column layouts where they fit.
- On phones and tablets, buttons and navigation controls aim for at least
  44 by 44 CSS pixels. Inputs use a 16px font, including the CMS. Content can
  wrap, including long titles, technology tags, and revision buttons. Code blocks
  retain their own horizontal scrolling rather than widening the whole page.
  The contact CAPTCHA switches to its compact layout when its form column is
  narrower than 300px and resets verification when changing size.
- Tablet CMS navigation becomes horizontal, and the project editor stacks below
  its list. The journal editor already stacks on smaller screens. The image grid
  can fit narrow editing panels.
- Page navigation moves keyboard focus to the main content without changing
  scroll position. The existing skip link, semantic headings, image descriptions,
  visible focus outlines, and reduced-motion support remain in use. Browser zoom
  is allowed by the viewport configuration.
- While a route's lazy component or navigation guard is pending, a polite
  loading indicator is shown and header destination links are temporarily disabled.
  The Menu button always remains available for opening and closing the disclosure.
  Destination links re-enable on success, cancellation, redirects, and errors. Failed page
  imports display a dismissible error with a reload option. Modified clicks
  retain the browser's new-tab/window behavior. Page-specific API loading
  indicators still handle fetching content after the route has opened.

These choices follow the W3C guidance for
[disclosure navigation](https://www.w3.org/WAI/ARIA/apg/patterns/disclosure/examples/disclosure-navigation/),
[reflow](https://www.w3.org/WAI/WCAG22/Understanding/reflow.html), and
[larger touch targets](https://www.w3.org/WAI/WCAG22/Understanding/target-size-enhanced.html).
This is not a claim that the entire site has passed a WCAG conformance audit.

## Manual checks

Run both Spring and Vite as described in `STARTUP.md`. In browser device tools,
check 320, 390, 768, 820, 1024, and 1440px widths, including phone landscape.
Repeat in English/Dutch and light/dark themes. Then check on an actual phone
and tablet; desktop emulation does not fully reproduce mobile browsers.

1. Open/close the Menu with touch, Enter, and Space. Verify its expanded state
   with a screen reader. Tab through links and settings; press Escape and check
   focus returns to the button. Navigate and check focus reaches the main content.
   Tap open/close repeatedly without navigating. With network throttling and
   cache disabled, select a first-visit route and check the loading indicator
   and temporarily disabled destination links. The Menu button must still open
   and close immediately while loading. Check that links re-enable on completion
   and that a failed route import offers recovery. Footer links and browser
   history can still change routes; old cancelled loads must not clear a newer
   pending navigation.
2. Check home, about, project lists/details, journal lists/details, contact,
   the not-found page, CMS login, and both CMS editors. No ordinary content
   should require page-level horizontal scrolling. Use realistic long titles,
   tags, stories, and image descriptions, not only empty/error states.
3. Zoom desktop to 200% and 400%, and increase browser text size. Check that
   navigation, actions, and fields remain available and the sticky header does
   not cover focused controls. Rotate devices with the menu open.
4. Fill the contact form and inspect validation messages and the CAPTCHA on
   narrow screens. Check the CMS image picker, rich editor toolbar, and history
   with content loaded. Do not submit test messages to production.
5. Enable reduced motion. Check that content is visible and animations respect
   the preference. Check image descriptions, link names, and form labels with
   VoiceOver or TalkBack. Check text and control contrast in both themes.

Formatting, lint, unit tests, and the production build are automated through
`npm run check`. They do not replace visual, touch, or assistive-technology checks.
Chrome verification on 15 October 2026 covered Home, About, Journal, and Contact
at 320, 393, 820, 1024, and 1280 CSS pixels. Wide Bulma column gaps were extending
About and Contact outside the viewport (12px per side on a 393px viewport, 8px
on a tablet). Those gaps now apply only on wide desktops. The final checks found
no document overflow on these pages and identical menu-button coordinates
between pages at each mobile/tablet width.

Ten repeated menu clicks and rapid double-clicks on Journal, plus repeated
double-clicks on About, toggled correctly in Chrome. Temporary instrumentation
measured the updated menu state at the next animation frame, roughly 2–12ms
after a click. This measures the frame callback, not the exact screen paint time.
The reported Firefox delay and button movement were not reproduced in Chrome;
Firefox, physical touch devices, and assistive-technology checks remain open.
