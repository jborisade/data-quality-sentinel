/**
 * js/layout.js
 * ---------------------------------------------------------------------------
 * Adds the parts every page shares: skip link, header with navigation, the
 * logged-in email address with a "Log out" button, an area for site-wide alerts,
 * and the footer. Pages only need <main id="main"> in their HTML.
 *
 * Usage at the top of a page script:
 *
 *   import { initLayout } from '../layout.js';
 *   const user = await initLayout();                      // protected page
 *   await initLayout({ requireAuth: false });             // login/register
 *
 * On a protected page initLayout calls GET /api/me. If the user is not logged
 * in, api.js gets a 401 and sends the browser to login.html, so the rest of
 * the page script never runs.
 */
import { USE_MOCK } from './config.js';
import { getMe, logout } from './api.js';
import { el, showError, setBusy, pageUrl } from './dom.js';

// Main navigation. Only pages that make sense without a dataset are here.
const MAIN_NAV = [
  { href: 'index.html', label: 'Datasets' },
  { href: 'upload.html', label: 'Upload CSV' },
];

// Pages about one dataset; shown as tabs by datasetNav().
const DATASET_PAGES = [
  { href: 'profile.html', label: 'Profile' },
  { href: 'rules.html', label: 'Rules' },
  { href: 'report.html', label: 'Report' },
  { href: 'history.html', label: 'History' },
];

/** The current file name, e.g. 'report.html'. '/' counts as 'index.html'. */
export function currentPage() {
  return location.pathname.split('/').pop() || 'index.html';
}

/**
 * Builds the shared layout. Returns { email } on protected pages, or null
 * on public pages or if /api/me failed for a reason other than 401.
 */
export async function initLayout({ requireAuth = true } = {}) {
  const main = document.getElementById('main');
  if (!main) throw new Error('layout.js: the page needs <main id="main">.');
  // Lets the skip link move keyboard focus into <main>.
  main.setAttribute('tabindex', '-1');

  const page = currentPage();
  const userArea = el('div', { class: 'site-user' });
  const alertArea = el('div', { class: 'site-alert', id: 'site-alert' });

  const header = el(
    'header',
    { class: 'site-header' },
    el(
      'div',
      { class: 'site-header-inner' },
      el('a', { class: 'brand', href: requireAuth ? 'index.html' : 'login.html' }, 'Data Quality Sentinel'),
      USE_MOCK ? el('span', { class: 'badge badge-warn', title: 'USE_MOCK is true in js/config.js' }, 'Mock data') : null,
      requireAuth ? buildMainNav(page) : null,
      userArea
    )
  );

  document.body.prepend(el('a', { class: 'skip-link', href: '#main' }, 'Skip to main content'), header, alertArea);
  document.body.append(buildFooter());

  if (!requireAuth) return null;

  try {
    const me = await getMe(); // a 401 here redirects to login.html
    userArea.replaceChildren(
      el('span', { class: 'site-username' }, el('span', { class: 'visually-hidden' }, 'Logged in as '), me.email || me.username || 'Account'),
      buildLogoutButton(alertArea)
    );
    return me;
  } catch (error) {
    // The server failed in some other way. Say so once at the top; the page's
    // own requests will show their own errors.
    showError(alertArea, error);
    return null;
  }
}

function buildMainNav(page) {
  return el(
    'nav',
    { class: 'site-nav', 'aria-label': 'Main' },
    el(
      'ul',
      {},
      MAIN_NAV.map((item) =>
        el('li', {}, el('a', { href: item.href, 'aria-current': item.href === page ? 'page' : null }, item.label))
      )
    )
  );
}

function buildLogoutButton(alertArea) {
  const button = el('button', { type: 'button', class: 'btn btn-secondary btn-small' }, 'Log out');
  button.addEventListener('click', async () => {
    setBusy(button, true, 'Logging out…');
    try {
      await logout();
      location.assign('login.html?loggedOut=1');
    } catch (error) {
      // Do not pretend the user is logged out if the server did not agree.
      setBusy(button, false);
      showError(alertArea, error);
    }
  });
  return button;
}

function buildFooter() {
  return el(
    'footer',
    { class: 'site-footer' },
    el('p', {}, 'Data Quality Sentinel · Matillion HackCamp 2026'),
    USE_MOCK
      ? el(
          'p',
          { class: 'muted' },
          'Mock data: nothing on this page comes from the server. Set USE_MOCK to false in js/config.js to use the real API.'
        )
      : null
  );
}

/**
 * Tabs linking the pages about one dataset (Profile, Rules, Report, History).
 * The current page is marked with aria-current="page".
 */
export function datasetNav(datasetId) {
  const page = currentPage();
  return el(
    'nav',
    { class: 'tabs', 'aria-label': 'Dataset pages' },
    el(
      'ul',
      {},
      DATASET_PAGES.map((item) =>
        el(
          'li',
          {},
          el(
            'a',
            { href: pageUrl(item.href, { datasetId }), 'aria-current': item.href === page ? 'page' : null },
            item.label
          )
        )
      )
    )
  );
}
