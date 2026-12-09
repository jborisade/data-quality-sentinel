/**
 * js/mock-data.js
 * ---------------------------------------------------------------------------
 * A fake server, used only when USE_MOCK is true in config.js. api.js calls
 * handleMock(operation, args) and gets back { status, data }, exactly as if a
 * real response had arrived, so errors go through the same code path.
 *
 * All data is synthetic. Names are placeholders and email addresses use
 * example.com / example.org, which are reserved and belong to nobody.
 *
 * Some values are deliberately hostile (a <script> tag, an <img onerror>, a
 * filename and a column name containing tags) so every page is tested against
 * XSS even in mock mode. They must appear on screen as plain text.
 *
 * Mock state lives in memory and resets on every page load (browser storage
 * is not allowed), so a rule you add disappears when you change page.
 *
 * Simulate problems by adding ?mock=... to any page URL:
 *   ?mock=401      every call says "not logged in" (you get sent to login)
 *   ?mock=404      dataset, rule and run calls say "not found"
 *   ?mock=500      every call fails with a server error
 *   ?mock=network  the server cannot be reached
 *   ?mock=empty    no datasets, rules, runs or rejected rows
 *   ?mock=slow     every call takes 3 seconds
 *
 * Mock logins: any username works. The password "wrong-password" fails.
 * Mock registration: the username "taken" is already in use.
 *
 * Quality scores here are invented numbers. They do not follow any formula,
 * because the real formula is not decided and belongs on the server.
 */
import { MOCK_DELAY_MS, upload, RULE_TYPES, FORMATS } from './config.js';

// ===========================================================================
// Data
// ===========================================================================

const datasets = [
  { id: 3, name: 'notes "Q4" <draft>.csv', rowCount: 37, createdAt: '2026-11-30T16:05:00Z' },
  { id: 2, name: 'orders.csv', rowCount: 2400, createdAt: '2026-11-25T14:30:00Z' },
  { id: 1, name: 'customers.csv', rowCount: 1000, createdAt: '2026-11-24T09:12:00Z' },
];

const profiles = new Map([
  [
    1,
    [
      col('customer_id', 'integer', 0, 999, 1001, 2000), // 999 distinct in 1000 rows: one duplicate
      col('full_name', 'text', 0, 998, 'Abel Placeholder', 'Zora Sample'),
      // '<' sorts before letters, so the hostile value is the minimum.
      col('email', 'text', 38, 941, "<script>alert('xss')</script>", 'zoe.sample@example.org'),
      col('age', 'integer', 15, 83, -4, 212), // negative and impossible ages
      col('country', 'text', 3, 12, 'AU', 'US'),
      col('signup_date', 'date', 0, 642, '2024-01-03', '2026-11-21'),
    ],
  ],
  [
    2,
    [
      col('order_id', 'integer', 11, 2389, 50001, 52400),
      col('customer_id', 'integer', 0, 870, 0, 99999), // includes keys with no customer
      col('amount', 'decimal', 0, 2104, -15.5, 18250),
      col('status', 'text', 4, 5, '<img src=x onerror=alert(1)>', 'shipped'),
      col('order_date', 'date', 0, 365, '2025-12-01', '2026-11-30'),
    ],
  ],
  [
    3,
    [
      col('note <b>bold</b>', 'text', 2, 35, 'call back', 'waiting on supplier'), // hostile column name
      col('created', 'date', 0, 30, '2026-10-01', '2026-11-30'),
    ],
  ],
]);

function col(name, type, nullCount, distinctCount, min, max) {
  return { name, type, nullCount, distinctCount, min, max };
}

// Every rule ever created. Deleting a rule only marks it deleted, so old run
// reports can still describe it.
const rules = [
  rule(1, 1, 'NOT_NULL', 'email', {}),
  rule(2, 1, 'FORMAT', 'email', { format: 'EMAIL' }),
  rule(3, 1, 'RANGE', 'age', { min: 0, max: 120 }),
  rule(4, 1, 'UNIQUE', 'customer_id', {}),
  rule(6, 2, 'NOT_NULL', 'order_id', {}),
  rule(7, 2, 'FOREIGN_KEY', 'customer_id', { refDatasetId: 1, refColumn: 'customer_id' }),
  rule(8, 2, 'RANGE', 'amount', { min: 0, max: 10000 }),
];

function rule(id, datasetId, type, column, params) {
  return { id, datasetId, type, column, params, deleted: false };
}

// Runs, oldest first. failures = [[ruleId, failedCount], ...]
const runs = [
  makeRun(11, 1, '2026-11-24T10:02:00Z', 64.0, 172, [[1, 96], [2, 58], [3, 21], [4, 9]]),
  makeRun(12, 1, '2026-11-25T09:40:00Z', 71.5, 139, [[1, 80], [2, 44], [3, 18], [4, 6]]),
  makeRun(13, 1, '2026-11-26T15:15:00Z', 78.0, 104, [[1, 61], [2, 33], [3, 12], [4, 4]]),
  makeRun(21, 2, '2026-11-26T10:00:00Z', 58.0, 198, [[6, 11], [7, 140], [8, 52]]),
  makeRun(14, 1, '2026-11-27T11:30:00Z', 76.2, 111, [[1, 66], [2, 35], [3, 13], [4, 4]]),
  makeRun(15, 1, '2026-11-28T16:45:00Z', 84.9, 76, [[1, 44], [2, 25], [3, 9], [4, 2]]),
  makeRun(22, 2, '2026-11-28T10:00:00Z', 66.3, 145, [[6, 11], [7, 96], [8, 40]]),
  makeRun(23, 2, '2026-11-30T10:00:00Z', 73.9, 99, [[6, 9], [7, 61], [8, 31]]),
  makeRun(16, 1, '2026-12-01T09:05:00Z', 87.5, 66, [[1, 38], [2, 21], [3, 7], [4, 2]]),
];

function makeRun(runId, datasetId, startedAt, score, failedRows, failures) {
  const totalRows = findDataset(datasetId).rowCount;
  return {
    runId,
    datasetId,
    startedAt,
    score,
    totalRows,
    failedRows,
    rules: failures.map(([ruleId, failed]) => {
      const r = findRule(ruleId);
      return { ruleId, type: r.type, column: r.column, passed: totalRows - failed, failed };
    }),
  };
}

let nextDatasetId = 4;
let nextRuleId = 100;
let nextRunId = 100;

// ===========================================================================
// Rejected rows: generated from each run's per-rule failure counts
// ===========================================================================

// Example bad values, keyed by "TYPE:column", then by TYPE.
const BAD_VALUES = {
  NOT_NULL: [''],
  'FORMAT:email': [
    'maria.example.com',
    'jon@@example.org',
    "<script>alert('xss')</script>",
    'test@',
    'sam at example dot com',
    'lee@example',
    ' ana@example.com',
  ],
  FORMAT: ['not-an-email'],
  'FORMAT:signup_date': ['2023-02-29', '2024-13-01', '31/12/2024'],
  DATE_RANGE: ['2023-02-29', '2023-12-31', '2027-01-01'],
  'RANGE:age': ['-4', '212', '-1', '150', '999', '-30', '121'],
  'RANGE:amount': ['-15.50', '18250.00', '-0.01', '12000.00', '10000.01'],
  RANGE: ['-1'],
  UNIQUE: ['1042', '1042', '1377', '1377', '1588', '1588'],
  FOREIGN_KEY: ['99999', '88888', '<img src=x onerror=alert(1)>', '0', '70012'],
};

function badValueFor(entry, i) {
  const pool = BAD_VALUES[`${entry.type}:${entry.column}`] ?? BAD_VALUES[entry.type] ?? ['?'];
  return pool[i % pool.length];
}

function reasonFor(r, value) {
  switch (r.type) {
    case 'NOT_NULL':
      return 'Value is missing';
    case 'FORMAT':
      return `Not a valid ${(FORMATS[r.params.format] ?? 'value').toLowerCase()}`;
    case 'DATE_RANGE':
      return `Date is outside the allowed range ${r.params.minDate} to ${r.params.maxDate}`;
    case 'RANGE':
      return `${value} is outside the allowed range ${r.params.min} to ${r.params.max}`;
    case 'UNIQUE':
      return 'Value appears more than once in this column';
    case 'FOREIGN_KEY': {
      const ref = findDataset(r.params.refDatasetId);
      return `No ${r.params.refColumn} with this value in ${ref ? ref.name : 'the other dataset'}`;
    }
    default:
      return 'Failed the rule';
  }
}

function rejectedRowsFor(run) {
  const rows = [];
  for (const entry of run.rules) {
    const r = findRule(entry.ruleId);
    for (let i = 0; i < entry.failed; i++) {
      // Deterministic "random" row numbers (1-based data rows, header excluded).
      const rowNumber = 1 + ((i * 97 + entry.ruleId * 211 + run.runId * 31) % run.totalRows);
      const value = badValueFor(entry, i);
      rows.push({ rowNumber, ruleId: entry.ruleId, column: entry.column, value, reason: reasonFor(r, value) });
    }
  }
  return rows.sort((a, b) => a.rowNumber - b.rowNumber || a.ruleId - b.ruleId);
}

/** Strict Gregorian calendar check used only by the offline mock server. */
function isIsoCalendarDate(value) {
  if (typeof value !== 'string' || !/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(value)) return false;
  const [year, month, day] = value.split('-').map(Number);
  if (year < 1 || month < 1 || month > 12 || day < 1) return false;
  const leap = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
  const monthDays = [31, leap ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
  return day <= monthDays[month - 1];
}

// ===========================================================================
// Lookups and replies
// ===========================================================================

function findDataset(id) {
  return datasets.find((d) => d.id === id) ?? null;
}
function findRule(id) {
  return rules.find((r) => r.id === id) ?? null;
}
function activeRules(datasetId) {
  return rules.filter((r) => r.datasetId === datasetId && !r.deleted);
}
function runsFor(datasetId) {
  return runs.filter((r) => r.datasetId === datasetId);
}
function latestRun(datasetId) {
  const list = runsFor(datasetId);
  return list.length ? list[list.length - 1] : null;
}

function datasetSummary(d) {
  const latest = latestRun(d.id);
  return { id: d.id, name: d.name, rowCount: d.rowCount, createdAt: d.createdAt, latestScore: latest ? latest.score : null };
}
function ruleView(r) {
  return { id: r.id, type: r.type, column: r.column, params: r.params };
}
function runView(run) {
  const { runId, datasetId, startedAt, score, totalRows, failedRows, rules: ruleResults } = run;
  return { runId, datasetId, startedAt, score, totalRows, failedRows, rules: ruleResults };
}

// structuredClone gives the page its own copy, so a page changing an object
// cannot change the mock "database" by accident.
const reply = (status, data) => ({ status, data: data === null ? null : structuredClone(data) });
const ok = (data) => reply(200, data);
const created = (data) => reply(201, data);
const noContent = () => reply(204, null);
const fail = (status, error) => reply(status, { error });
const notFound = () => fail(404, 'Not found');

const delay = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function scenario() {
  try {
    return new URLSearchParams(globalThis.location?.search ?? '').get('mock') ?? '';
  } catch {
    return '';
  }
}

// ===========================================================================
// Handlers: one per api.js function
// ===========================================================================

const handlers = {
  getMe: () => ok({ username: 'demo.user' }),

  login: ({ username, password }) => {
    if (!username || !password) return fail(400, 'Enter your username and password.');
    if (password === 'wrong-password') return fail(401, 'Incorrect username or password.');
    return ok({ username });
  },

  register: ({ username, password }) => {
    if (!/^[A-Za-z0-9._-]{3,30}$/.test(username ?? '')) {
      return fail(400, 'Usernames are 3 to 30 characters: letters, numbers, dots, dashes or underscores.');
    }
    if ((password ?? '').length < 8) return fail(400, 'Use a password of at least 8 characters.');
    if (username.toLowerCase() === 'taken') return fail(409, 'That username is already taken. Choose another.');
    return created({ username });
  },

  logout: () => noContent(),

  listDatasets: (_args, mode) => ok(mode === 'empty' ? [] : datasets.map(datasetSummary)),

  // Repeats the browser's checks, as the real server must.
  uploadDataset: async ({ file }) => {
    if (!file || !String(file.name).toLowerCase().endsWith('.csv')) {
      return fail(400, 'Only .csv files can be uploaded. Save the file as CSV and try again.');
    }
    if (file.size > upload.maxBytes) return fail(413, 'The file is larger than 5 MB. Split it and try again.');

    const lines = (await file.text()).split(/\r?\n/).filter((line) => line.trim() !== '');
    if (lines.length < 2) return fail(400, 'The file needs a header row and at least one data row.');

    // Rough header split, good enough for a mock. The real server must use a
    // proper CSV parser (quoted commas, escaped quotes).
    const names = lines[0]
      .split(',')
      .map((name) => name.trim().replace(/^"(.*)"$/, '$1'))
      .filter((name) => name !== '')
      .slice(0, 100);
    if (names.length === 0) return fail(400, 'The first line must be a header row with column names.');

    const dataset = { id: nextDatasetId++, name: file.name, rowCount: lines.length - 1, createdAt: new Date().toISOString() };
    datasets.unshift(dataset);
    // The mock does not calculate statistics, so they show as '—'.
    profiles.set(dataset.id, names.map((name) => col(name, 'text', null, null, null, null)));
    return created(datasetSummary(dataset));
  },

  getProfile: ({ datasetId }) => {
    const d = findDataset(datasetId);
    if (!d) return notFound();
    return ok({ datasetId: d.id, name: d.name, rowCount: d.rowCount, columns: profiles.get(d.id) ?? [] });
  },

  listRules: ({ datasetId }, mode) => {
    if (!findDataset(datasetId)) return notFound();
    return ok(mode === 'empty' ? [] : activeRules(datasetId).map(ruleView));
  },

  // Repeats the checks P4's server code must make.
  createRule: ({ datasetId, rule: input }) => {
    if (!findDataset(datasetId)) return notFound();
    const columns = (profiles.get(datasetId) ?? []).map((c) => c.name);
    const params = input?.params ?? {};

    if (!input || !Object.hasOwn(RULE_TYPES, input.type)) return fail(400, 'Choose a rule type.');
    if (!columns.includes(input.column)) return fail(400, 'Choose a column from this dataset.');

    if (input.type === 'RANGE') {
      const { min, max } = params;
      if (!Number.isFinite(min) || !Number.isFinite(max)) return fail(400, 'Enter a minimum and a maximum number.');
      if (min > max) return fail(400, 'The minimum must be less than or equal to the maximum.');
    }
    if (input.type === 'DATE_RANGE') {
      if (!isIsoCalendarDate(params.minDate) || !isIsoCalendarDate(params.maxDate)) {
        return fail(400, 'Enter real dates in YYYY-MM-DD format.');
      }
      if (params.minDate > params.maxDate) return fail(400, 'The minimum date must not be later than the maximum date.');
    }
    if (input.type === 'FORMAT' && !Object.hasOwn(FORMATS, params.format)) return fail(400, 'Choose a format.');
    if (input.type === 'FOREIGN_KEY') {
      // The real server must also check that the other dataset belongs to the
      // same user, or this becomes a way to probe other people's data.
      const refColumns = (profiles.get(params.refDatasetId) ?? []).map((c) => c.name);
      if (!findDataset(params.refDatasetId)) return fail(400, 'Choose the dataset that holds the keys.');
      if (!refColumns.includes(params.refColumn)) return fail(400, 'Choose a column from the other dataset.');
    }

    const cleanParams =
      input.type === 'RANGE'
        ? { min: params.min, max: params.max }
        : input.type === 'DATE_RANGE'
          ? { minDate: params.minDate, maxDate: params.maxDate }
          : input.type === 'FORMAT'
            ? { format: params.format }
            : input.type === 'FOREIGN_KEY'
              ? { refDatasetId: params.refDatasetId, refColumn: params.refColumn }
              : {};
    const newRule = rule(nextRuleId++, datasetId, input.type, input.column, cleanParams);
    rules.push(newRule);
    return created(ruleView(newRule));
  },

  deleteRule: ({ ruleId }) => {
    const r = findRule(ruleId);
    if (!r || r.deleted) return notFound();
    r.deleted = true;
    return noContent();
  },

  startRun: ({ datasetId }) => {
    const d = findDataset(datasetId);
    if (!d) return notFound();
    const active = activeRules(datasetId);
    if (active.length === 0) return fail(400, 'This dataset has no rules yet. Add a rule on the Rules page, then run the rules again.');

    const previous = latestRun(datasetId);
    const failures = active.map((r) => {
      const before = previous?.rules.find((entry) => entry.ruleId === r.id);
      const failed = before ? before.failed : 1 + ((r.id * 17) % 40);
      return [r.id, Math.min(failed, d.rowCount)];
    });
    const sum = failures.reduce((total, [, failed]) => total + failed, 0);
    // Invented score: the mock just repeats the last one (or 80).
    const run = makeRun(nextRunId++, datasetId, new Date().toISOString(), previous ? previous.score : 80, Math.min(sum, d.rowCount), failures);
    runs.push(run);
    return created(runView(run));
  },

  listRuns: ({ datasetId }, mode) => {
    if (!findDataset(datasetId)) return notFound();
    if (mode === 'empty') return ok([]);
    // Newest first. Pages should still sort for themselves: the contract
    // does not promise an order.
    const list = runsFor(datasetId)
      .map(({ runId, startedAt, score }) => ({ runId, startedAt, score }))
      .reverse();
    return ok(list);
  },

  getRun: ({ runId }) => {
    const run = runs.find((r) => r.runId === runId);
    return run ? ok(runView(run)) : notFound();
  },

  getRejected: ({ runId, page, pageSize }, mode) => {
    const run = runs.find((r) => r.runId === runId);
    if (!run) return notFound();
    const size = Math.min(Math.max(pageSize, 1), 100); // match the live server page-size limit
    const all = mode === 'empty' ? [] : rejectedRowsFor(run);
    const start = (page - 1) * size;
    return ok({ runId, page, pageSize: size, total: all.length, rows: all.slice(start, start + size) });
  },
};

// Operations that take an ID, for ?mock=404.
const ID_OPERATIONS = new Set(['getProfile', 'listRules', 'createRule', 'deleteRule', 'startRun', 'listRuns', 'getRun', 'getRejected']);
const PUBLIC_OPERATIONS = new Set(['login', 'register']);

/** Entry point used by api.js. Returns { status, data }. */
export async function handleMock(operation, args = {}) {
  const mode = scenario();
  await delay(mode === 'slow' ? 3000 : MOCK_DELAY_MS);

  if (mode === 'network') return { status: 0, data: null };
  if (mode === '500') return fail(500, 'The database is not responding (simulated). Try again in a moment.');
  if (mode === '401' && !PUBLIC_OPERATIONS.has(operation)) return fail(401, 'Not logged in');
  if (mode === '404' && ID_OPERATIONS.has(operation)) return notFound();

  const handler = handlers[operation];
  if (!handler) return fail(500, `The mock server has no handler for "${operation}".`);
  return handler(args, mode);
}
