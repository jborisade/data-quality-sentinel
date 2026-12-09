/**
 * js/config.js
 * ---------------------------------------------------------------------------
 * Every setting the team may need to change lives here, so each change is a
 * one-line edit. No other file should hard-code an API path.
 */

// true  = pages use the fake server in mock-data.js.
// false = pages call the Spring Boot backend. Authentication is form-based.
export const USE_MOCK = false;

// Added in front of every API path. Leave it as '' so requests go to the same
// server that served the page (Spring Boot). Pointing it at another origin
// (for example Live Server on :5500 calling Spring on :8080) needs CORS and
// cookie settings on the server, so only do that if the team agrees.
export const API_BASE = '';

// Encodes one URL path segment. IDs are validated before they reach here, but
// encoding as well means nothing odd can ever change the shape of the path.
const seg = (value) => encodeURIComponent(String(value));

// API paths from CONTRACT.md. The comment says who owns each endpoint.
export const paths = {
  // Auth (P1)
  register: '/register',
  login: '/login',
  logout: '/logout',
  me: '/api/me',
  // Datasets (P2)
  datasets: '/api/datasets',
  // Profile (P3)
  profile: (datasetId) => `/api/datasets/${seg(datasetId)}/profile`,
  // Rules (P4)
  rules: (datasetId) => `/api/datasets/${seg(datasetId)}/rules`,
  rule: (ruleId) => `/api/rules/${seg(ruleId)}`,
  // Runs (P5 and P6)
  runs: (datasetId) => `/api/datasets/${seg(datasetId)}/runs`,
  run: (runId) => `/api/runs/${seg(runId)}`,
  rejected: (runId) => `/api/runs/${seg(runId)}/rejected`,
  // Clean rows and downloads (Chunks 20 and 21)
  clean: (runId) => `/api/runs/${seg(runId)}/clean`,
  cleanCsv: (runId) => `/api/runs/${seg(runId)}/clean.csv`,
  reportPdf: (runId) => `/api/runs/${seg(runId)}/report.pdf`,
};

// CSRF cookie and header names used by the Spring Security cookie repository.
// api.js obtains the cookie from /csrf and sends it on POST/DELETE requests.
export const csrf = {
  cookieName: 'XSRF-TOKEN',
  headerName: 'X-XSRF-TOKEN',
  endpoint: '/csrf',
};

// Upload limits checked in the browser for quick feedback.
// The server MUST check them too, because browser checks are easy to bypass.
export const upload = {
  maxBytes: 5 * 1024 * 1024, // 5 MB
  extensions: ['.csv'],
  fieldName: 'file', // multipart field name P2's controller reads
};

// Fixed rule types accepted by the backend and displayed in the rule form.
export const RULE_TYPES = {
  NOT_NULL: 'Not empty',
  UNIQUE: 'Unique',
  DATA_TYPE: 'Data type',
  RANGE: 'Value range',
  LENGTH: 'Text length',
  FORMAT: 'Format',
  PATTERN: 'Pattern',
  ALLOWED_VALUES: 'Allowed values',
  DATE: 'Date check',
  DATE_RANGE: 'Date range',
  CROSS_COLUMN: 'Compare two columns',
  FOREIGN_KEY: 'Must exist in another dataset',
};

// Choices for the newer rule types. The keys must match the Java enums exactly.
export const DATA_TYPES = {
  NUMBER: 'Number',
  INTEGER: 'Whole number',
  DATE: 'Date (YYYY-MM-DD)',
  BOOLEAN: 'True or false',
};

export const PATTERNS = {
  EMAIL: 'Email address',
  UK_POSTCODE: 'UK postcode',
  UK_PHONE: 'UK phone number',
  DIGITS: 'Digits only',
  LETTERS: 'Letters only',
  CUSTOM: 'Custom (write your own)',
};

// DATE rule layouts. Here the key is the exact text the backend expects.
export const DATE_STYLES = {
  'yyyy-MM-dd': 'yyyy-MM-dd (2026-12-08)',
  'dd/MM/yyyy': 'dd/MM/yyyy (08/12/2026)',
  'MM/dd/yyyy': 'MM/dd/yyyy (12/08/2026)',
};

export const OPERATORS = {
  EQUAL: 'must equal',
  NOT_EQUAL: 'must not equal',
  LESS_THAN: 'must be less than / before',
  LESS_OR_EQUAL: 'must be less than or equal to',
  GREATER_THAN: 'must be greater than / after',
  GREATER_OR_EQUAL: 'must be greater than or equal to',
};

// Same limits as the backend (RuleSettings, PatternRule).
export const MAX_ALLOWED_VALUES = 50;
export const MAX_ALLOWED_VALUE_LENGTH = 100;
export const MAX_REGEX_LENGTH = 200;

// Fixed FORMAT allow-list. DATE means strict ISO YYYY-MM-DD calendar dates.
// User-supplied regular expressions and arbitrary date patterns are not accepted.
export const FORMATS = {
  EMAIL: 'Email address',
  DATE: 'ISO date (YYYY-MM-DD)',
};

// Rows per page on the rejected-rows table.
export const REJECTED_PAGE_SIZE = 50;

// Scores below this number are shown in amber. This is a display choice only:
// the score itself always comes from the server and is never calculated here.
// Agree the value with the team once the client explains the scoring formula.
export const SCORE_WARN_BELOW = 80;

// Pages a user can be sent back to after logging in (login.html?next=...).
// Anything not on this list is ignored, which blocks open-redirect tricks.
export const PROTECTED_PAGES = [
  'index.html',
  'upload.html',
  'profile.html',
  'rules.html',
  'report.html',
  'history.html',
];

// Pretend network delay in mock mode, so loading states are visible.
export const MOCK_DELAY_MS = 350;
