/**
 * js/api.js
 * ---------------------------------------------------------------------------
 * The ONLY file that talks to the server. Pages call the named functions at
 * the bottom (listDatasets, getRun, ...) and never call fetch themselves.
 *
 * What this file does for every request:
 *   1. Mock switch: if USE_MOCK is true, the answer comes from mock-data.js.
 *   2. CSRF: POST and DELETE requests carry the CSRF token (one section below).
 *   3. Errors: every failure becomes an ApiError whose message is safe to show
 *      to the user (always render it with textContent).
 *   4. 401: the browser is sent to login.html.
 *
 * It never logs request or response data, and never uses browser storage.
 */
import {
  USE_MOCK,
  API_BASE,
  paths,
  csrf,
  upload,
  PROTECTED_PAGES,
  REJECTED_PAGE_SIZE,
} from './config.js';

// ===========================================================================
// Errors
// ===========================================================================

export const MESSAGES = {
  // Used for both 403 and 404, so nobody can tell whether a record exists
  // but belongs to someone else.
  notFound:
    'Not found, or you do not have access to it. Check the link, or go back to your datasets.',
  network: 'Could not reach the server. Check your connection and try again.',
  sessionEnded: 'Your session has ended. Log in again.',
  unreadable:
    'The server sent a reply this page could not read. The API may not match CONTRACT.md: tell the team.',
};

export class ApiError extends Error {
  /**
   * @param {number} status  HTTP status, or 0 if the server could not be reached
   * @param {string} kind    'unauthorised' | 'not-found' | 'invalid' | 'server' | 'network'
   * @param {string} message Text that is safe to show the user, as plain text
   */
  constructor(status, kind, message) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.kind = kind;
  }
}

/** Turns a failed status (and the parsed body, if any) into an ApiError. */
function errorFor(status, data) {
  if (status === 0) return new ApiError(0, 'network', MESSAGES.network);
  if (status === 401) {
    return new ApiError(401, 'unauthorised', serverMessage(data) || MESSAGES.sessionEnded);
  }
  if (status === 403 || status === 404) {
    // Deliberately ignore the server's message here: it might reveal more
    // than "not found or not yours".
    return new ApiError(status, 'not-found', MESSAGES.notFound);
  }
  const fromServer = serverMessage(data);
  if (status >= 400 && status < 500) {
    return new ApiError(
      status,
      'invalid',
      fromServer || `The request was rejected (HTTP ${status}). Check what you entered and try again.`
    );
  }
  return new ApiError(
    status,
    'server',
    fromServer || `The server could not complete the request (HTTP ${status}). Try again in a moment.`
  );
}

/** Reads { "error": "..." } from a response body, if it is there. */
function serverMessage(data) {
  if (data && typeof data.error === 'string' && data.error.trim() !== '') {
    // Cap the length so a huge message (or a stack trace) cannot flood the page.
    return data.error.trim().slice(0, 300);
  }
  return null;
}

// ===========================================================================
// IDs and login redirects
// ===========================================================================

/**
 * Returns value as a positive whole number, or null if it is anything else.
 * Accepts numbers (from JSON) and strings (from the URL). Rejects "0", "-1",
 * "1.5", "1e3", " 7", "007" and anything too large to be exact.
 */
export function toPositiveId(value) {
  const text = String(value ?? '');
  if (!/^[1-9][0-9]{0,14}$/.test(text)) return null;
  const number = Number(text);
  return Number.isSafeInteger(number) ? number : null;
}

function requireId(value, label) {
  const id = toPositiveId(value);
  if (id === null) {
    throw new ApiError(
      400,
      'invalid',
      `That ${label} is not valid. Check the link, or go back to your datasets.`
    );
  }
  return id;
}

/**
 * Checks a ?next= value before login.html follows it. Only a page from
 * PROTECTED_PAGES, optionally with a simple query string, is allowed, so
 * nobody can craft a login link that sends users to another website.
 * Returns the value if safe, otherwise null.
 */
export function safeNextPage(value) {
  if (typeof value !== 'string') return null;
  const match = /^([a-z]+\.html)(\?[A-Za-z0-9=&]*)?$/.exec(value);
  if (!match || !PROTECTED_PAGES.includes(match[1])) return null;
  return value;
}

/** Sends the browser to the login page, remembering where the user was. */
export function redirectToLogin() {
  const file = location.pathname.split('/').pop() || 'index.html';
  if (file === 'login.html') return; // already there: avoid a redirect loop

  const params = new URLSearchParams(location.search);
  params.delete('mock'); // mock-mode test switch; do not carry it back
  const query = params.toString();
  const next = safeNextPage(query ? `${file}?${query}` : file);

  location.assign(next ? `login.html?next=${encodeURIComponent(next)}` : 'login.html');
}

// ===========================================================================
// CSRF: the only place the CSRF scheme is handled. P1 may change it.
// ===========================================================================
//
// How it works (Spring Security CookieCsrfTokenRepository):
//   - The server puts a random token in a cookie named XSRF-TOKEN. The cookie
//     is readable by JavaScript on purpose (it must NOT be HttpOnly).
//   - On every POST and DELETE we copy the token into the X-XSRF-TOKEN header.
//   - Another website can make the browser send our cookies, but it cannot
//     READ them, so it cannot set the header. The server rejects requests
//     where header and cookie do not match.
// The session cookie itself stays HttpOnly and is never touched here.

function readCookie(name) {
  const prefix = `${name}=`;
  for (const part of document.cookie.split(';')) {
    const trimmed = part.trim();
    if (trimmed.startsWith(prefix)) {
      try {
        return decodeURIComponent(trimmed.slice(prefix.length));
      } catch {
        return null; // badly encoded cookie: treat as missing
      }
    }
  }
  return null;
}

async function csrfHeaders() {
  let token = readCookie(csrf.cookieName);
  if (!token) {
    // No cookie yet, for example on a first visit straight to the login form.
    // GET /csrf resolves Spring's deferred token and causes the cookie to be set.
    try {
      await fetch(API_BASE + csrf.endpoint, { credentials: credentialsMode(), cache: 'no-store' });
    } catch {
      // Network problem: the real request below will report it.
    }
    token = readCookie(csrf.cookieName);
  }
  return token ? { [csrf.headerName]: token } : {};
}

// ===========================================================================
// Sending requests
// ===========================================================================

// Same origin: send cookies normally. Another origin: cookies need 'include'
// (and the server must allow it with CORS).
function credentialsMode() {
  return API_BASE ? 'include' : 'same-origin';
}

function toQueryString(query) {
  if (!query) return '';
  const parts = Object.entries(query)
    .filter(([, value]) => value !== undefined && value !== null)
    .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(String(value))}`);
  return parts.length ? `?${parts.join('&')}` : '';
}

async function sendToServer(method, path, { json, formData, query }) {
  const headers = { Accept: 'application/json' };
  let body;
  if (formData) {
    // Do NOT set Content-Type for uploads: the browser adds it, including the
    // multipart "boundary" the server needs.
    body = formData;
  } else if (json !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(json);
  }
  if (method === 'POST' || method === 'PUT' || method === 'PATCH' || method === 'DELETE') {
    Object.assign(headers, await csrfHeaders());
  }

  let response;
  try {
    response = await fetch(API_BASE + path + toQueryString(query), {
      method,
      headers,
      body,
      credentials: credentialsMode(),
      cache: 'no-store', // private data: do not let the browser cache it
      redirect: 'manual', // see the opaqueredirect check below
    });
  } catch {
    return { status: 0, data: null };
  }

  // If the server answers an API call with a redirect (Spring Security's
  // default for "not logged in" is a 302 to its own login page), treat it as
  // 401. P1 should make /api/** return a plain 401 instead.
  if (response.type === 'opaqueredirect') return { status: 401, data: null };

  const text = await response.text();
  if (!text) return { status: response.status, data: null };
  try {
    return { status: response.status, data: JSON.parse(text) };
  } catch {
    if (response.ok) throw new ApiError(response.status, 'server', MESSAGES.unreadable);
    return { status: response.status, data: null }; // error page that is not JSON
  }
}

/**
 * Sends Spring Security's standard form-login request. Spring expects
 * application/x-www-form-urlencoded fields named email and password; it does
 * not accept the JSON username/password payload used by the old mock contract.
 * The server follows the normal form-login redirects to index.html or back to
 * login.html with an error query parameter.
 */
async function submitSpringForm(path, fields) {
  const body = new URLSearchParams();
  for (const [name, value] of Object.entries(fields)) body.set(name, value);

  let response;
  try {
    response = await fetch(API_BASE + path, {
      method: 'POST',
      headers: {
        Accept: 'text/html',
        'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
        ...(await csrfHeaders()),
      },
      body: body.toString(),
      credentials: credentialsMode(),
      cache: 'no-store',
      redirect: 'follow',
    });
  } catch {
    throw new ApiError(0, 'network', MESSAGES.network);
  }

  if (response.status === 403) {
    throw new ApiError(403, 'invalid', 'Your security token has expired or is missing. Refresh this page and try again.');
  }
  if (!response.ok) throw errorFor(response.status, null);
  const destination = new URL(response.url, location.href);
  if (destination.origin !== location.origin) {
    throw new ApiError(500, 'server', 'The server returned an unexpected login destination.');
  }
  return destination.href;
}

// Loaded only in mock mode, so the real site never downloads the fake data.
let mockModule = null;

async function sendToMock(operation, args) {
  mockModule ??= await import('./mock-data.js');
  return mockModule.handleMock(operation, args);
}

/**
 * Sends one request and returns the parsed JSON (or null for an empty reply).
 * Throws ApiError on failure.
 *
 * @param {string} method  'GET' | 'POST' | 'DELETE'
 * @param {string} path    from config.paths
 * @param {object} options json | formData | query: what to send
 *                         mock: [operationName, args] for mock-data.js
 *                         redirectOn401: false on login/register, where a 401
 *                         means "wrong password", not "session ended"
 */
async function send(method, path, { json, formData, query, mock, redirectOn401 = true } = {}) {
  const { status, data } = USE_MOCK
    ? await sendToMock(mock[0], mock[1])
    : await sendToServer(method, path, { json, formData, query });

  if (status >= 200 && status < 300) return data;

  if (status === 401 && redirectOn401) {
    redirectToLogin();
    // The browser is leaving this page. Return a promise that never settles,
    // so the page stays in its loading state instead of flashing an error.
    return new Promise(() => {});
  }
  throw errorFor(status, data);
}

// ===========================================================================
// Upload checks
// ===========================================================================

function formatMegabytes(bytes) {
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

/**
 * Returns a message saying what is wrong with the file, or null if it is OK.
 *
 * These checks are for quick, friendly feedback only: anyone can bypass them.
 * P2's server code MUST repeat them (extension, size, and that the content
 * really is CSV), and spring.servlet.multipart.max-file-size and
 * max-request-size must be set to 5MB (Spring's default file limit is 1MB).
 *
 * We do not check file.type: browsers report CSV files inconsistently
 * ('text/csv', 'application/vnd.ms-excel' on Windows, or '').
 */
export function validateUploadFile(file) {
  if (!file) return 'Choose a CSV file to upload.';
  const name = String(file.name || '').toLowerCase();
  if (!upload.extensions.some((ext) => name.endsWith(ext))) {
    return 'Only .csv files can be uploaded. Save the file as CSV and try again.';
  }
  if (file.size === 0) {
    return 'This file is empty. Choose a CSV file with a header row and at least one data row.';
  }
  if (file.size > upload.maxBytes) {
    return `This file is ${formatMegabytes(file.size)}. The limit is ${formatMegabytes(
      upload.maxBytes
    )}. Split it into smaller files and upload them one at a time.`;
  }
  return null;
}

// ===========================================================================
// Endpoints: one function per endpoint in CONTRACT.md
// ===========================================================================

// ---- Auth (P1) ------------------------------------------------------------

/** GET /api/me -> { email }. Pass { redirectOn401: false } to just check. */
export function getMe({ redirectOn401 = true } = {}) {
  return send('GET', paths.me, { mock: ['getMe', {}], redirectOn401 });
}

/** POST /login using Spring Security form fields: email and password. */
export async function login(email, password) {
  if (USE_MOCK) {
    return send('POST', paths.login, {
      json: { email, password },
      mock: ['login', { username: email, password }],
      redirectOn401: false,
    });
  }
  return { redirectUrl: await submitSpringForm(paths.login, { email, password }) };
}

/** POST /register using the form fields expected by AuthController. */
export async function register(email, password) {
  if (USE_MOCK) {
    return send('POST', paths.register, {
      json: { email, password },
      mock: ['register', { username: email, password }],
      redirectOn401: false,
    });
  }
  return { redirectUrl: await submitSpringForm(paths.register, { email, password }) };
}

/** POST /logout (Spring Security form logout). */
export async function logout() {
  if (USE_MOCK) return send('POST', paths.logout, { mock: ['logout', {}] });
  await submitSpringForm(paths.logout, {});
  return null;
}

// ---- Datasets (P2) --------------------------------------------------------

/** GET /api/datasets -> [{ id, name, rowCount, createdAt, latestScore }] */
export function listDatasets() {
  return send('GET', paths.datasets, { mock: ['listDatasets', {}] });
}

/** POST /api/datasets (multipart, field "file") -> the new dataset. */
export async function uploadDataset(file) {
  const problem = validateUploadFile(file);
  if (problem) throw new ApiError(400, 'invalid', problem);

  const formData = new FormData();
  formData.append(upload.fieldName, file, file.name);
  return send('POST', paths.datasets, { formData, mock: ['uploadDataset', { file }] });
}

// ---- Profile (P3) ---------------------------------------------------------

/** GET /api/datasets/{id}/profile */
export async function getProfile(datasetId) {
  const id = requireId(datasetId, 'dataset link');
  return send('GET', paths.profile(id), { mock: ['getProfile', { datasetId: id }] });
}

// ---- Rules (P4) -----------------------------------------------------------

/** GET /api/datasets/{id}/rules */
export async function listRules(datasetId) {
  const id = requireId(datasetId, 'dataset link');
  return send('GET', paths.rules(id), { mock: ['listRules', { datasetId: id }] });
}

/** POST /api/datasets/{id}/rules with { type, column, params } */
export async function createRule(datasetId, rule) {
  const id = requireId(datasetId, 'dataset link');
  return send('POST', paths.rules(id), {
    json: rule,
    mock: ['createRule', { datasetId: id, rule }],
  });
}

/** DELETE /api/rules/{ruleId} */
export async function deleteRule(ruleId) {
  const id = requireId(ruleId, 'rule');
  return send('DELETE', paths.rule(id), { mock: ['deleteRule', { ruleId: id }] });
}

// ---- Runs (P5 and P6) -----------------------------------------------------

/** POST /api/datasets/{id}/runs -> the finished run (same shape as getRun). */
export async function startRun(datasetId) {
  const id = requireId(datasetId, 'dataset link');
  return send('POST', paths.runs(id), { mock: ['startRun', { datasetId: id }] });
}

/** GET /api/datasets/{id}/runs -> [{ runId, startedAt, score }] */
export async function listRuns(datasetId) {
  const id = requireId(datasetId, 'dataset link');
  return send('GET', paths.runs(id), { mock: ['listRuns', { datasetId: id }] });
}

/** GET /api/runs/{runId} */
export async function getRun(runId) {
  const id = requireId(runId, 'run link');
  return send('GET', paths.run(id), { mock: ['getRun', { runId: id }] });
}

/** GET /api/runs/{runId}/rejected?page=&pageSize= */
export async function getRejected(runId, page = 1, pageSize = REJECTED_PAGE_SIZE) {
  const id = requireId(runId, 'run link');
  const pageNumber = requireId(page, 'page number');
  const size = requireId(pageSize, 'page size');
  return send('GET', paths.rejected(id), {
    query: { page: pageNumber, pageSize: size },
    mock: ['getRejected', { runId: id, page: pageNumber, pageSize: size }],
  });
}

/** GET /api/runs/{runId}/clean?page=&pageSize= -> one page of rows that passed every rule */
export async function getClean(runId, page = 1, pageSize = REJECTED_PAGE_SIZE) {
  const id = requireId(runId, 'run link');
  const pageNumber = requireId(page, 'page number');
  const size = requireId(pageSize, 'page size');
  return send('GET', paths.clean(id), {
    query: { page: pageNumber, pageSize: size },
    mock: ['getClean', { runId: id, page: pageNumber, pageSize: size }],
  });
}

/** GET /api/runs/{runId}/clean.csv -> saves the clean rows as a CSV file */
export async function downloadCleanCsv(runId) {
  const id = requireId(runId, 'run link');
  return downloadFile(paths.cleanCsv(id), `clean_run${id}.csv`);
}

/** GET /api/runs/{runId}/report.pdf -> saves the report as a PDF file */
export async function downloadReportPdf(runId) {
  const id = requireId(runId, 'run link');
  return downloadFile(paths.reportPdf(id), `report_run${id}.pdf`);
}

/**
 * Fetches a file with the session cookie and hands it to the browser as a
 * download. Errors become the same safe ApiError messages as other requests.
 */
async function downloadFile(path, fallbackName) {
  if (USE_MOCK) {
    throw new ApiError(0, 'invalid', 'Downloads need the real server. Turn off USE_MOCK in config.js.');
  }

  let response;
  try {
    response = await fetch(API_BASE + path, {
      method: 'GET',
      credentials: credentialsMode(),
      cache: 'no-store',
      redirect: 'manual',
    });
  } catch {
    throw new ApiError(0, 'network', MESSAGES.network);
  }

  if (response.type === 'opaqueredirect' || response.status === 401) {
    redirectToLogin();
    return new Promise(() => {});
  }
  if (!response.ok) {
    let data = null;
    try {
      data = await response.json();
    } catch {
      // Not JSON: use the generic message for this status.
    }
    throw errorFor(response.status, data);
  }

  const blob = await response.blob();
  const link = document.createElement('a');
  link.href = URL.createObjectURL(blob);
  link.download = fileNameFrom(response.headers.get('Content-Disposition')) || fallbackName;
  document.body.append(link);
  link.click();
  link.remove();
  // Give the browser a moment to start the download before freeing the memory.
  setTimeout(() => URL.revokeObjectURL(link.href), 10000);
}

/** Reads a plain, safe filename from Content-Disposition, or returns null. */
function fileNameFrom(header) {
  const match = /filename="?([A-Za-z0-9._-]{1,120})"?/.exec(header ?? '');
  return match ? match[1] : null;
}
