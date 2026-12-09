/**
 * js/pages/report.js
 * ---------------------------------------------------------------------------
 * Shows one completed run: server-supplied score, per-rule results and
 * rejected rows. The score is displayed but never calculated in the browser.
 */
import {
  downloadCleanCsv,
  downloadReportPdf,
  getClean,
  getRejected,
  getRun,
  listDatasets,
  listRuns,
  startRun,
  MESSAGES,
} from '../api.js';
import { RULE_TYPES, REJECTED_PAGE_SIZE, SCORE_WARN_BELOW } from '../config.js';
import {
  el,
  buildTable,
  showLoading,
  showError,
  setBusy,
  formatDate,
  formatNumber,
  formatPercent,
  formatScore,
  getIdFromQuery,
  pageUrl,
  setTitle,
} from '../dom.js';
import { initLayout, datasetNav } from '../layout.js';

const main = document.getElementById('main');
await initLayout();
setTitle('Report');

const params = new URLSearchParams(location.search);
const datasetId = getIdFromQuery('datasetId');
const hasRunId = params.has('runId');
const runId = hasRunId ? getIdFromQuery('runId') : null;

const headerTitle = el('h1', { id: 'page-title' }, 'Quality report');
const subtitle = el('p', { class: 'subtitle' }, 'Review the latest run and the rows that failed checks.');
const runButton = el('button', { type: 'button', class: 'btn' }, 'Run rules now');
const runButtonHint = el('p', { class: 'hint' }, 'Runs all configured supported rule types for this dataset.');
const header = el(
  'div',
  { class: 'page-header' },
  el('div', {}, headerTitle, subtitle),
  el('div', { class: 'actions' }, runButton, runButtonHint)
);
const navigation = el('div');
const actionAlert = el('div', { 'aria-live': 'polite' });
const results = el('div', { id: 'report-results', 'aria-live': 'polite' });
main.replaceChildren(header, navigation, actionAlert, results);

let activeDataset = null;
let activeRun = null;
let rejectedPage = 1;
let cleanPage = 1;

runButton.addEventListener('click', runRules);

await loadReport();

async function loadReport() {
  if (datasetId === null || (hasRunId && runId === null)) {
    showError(results, 'This report link is not valid. Go back to your datasets and open the report again.');
    return;
  }

  showLoading(results, 'Loading report…');
  try {
    const datasets = await listDatasets();
    if (!Array.isArray(datasets)) throw new Error('The datasets response was not a list.');
    activeDataset = datasets.find((item) => item.id === datasetId) ?? null;
    if (!activeDataset) {
      showError(results, MESSAGES.notFound);
      return;
    }

    headerTitle.textContent = `Quality report: ${activeDataset.name}`;
    subtitle.textContent = 'Review the latest run and the rows that failed checks.';
    navigation.replaceChildren(datasetNav(datasetId));

    let selectedRunId = runId;
    if (!hasRunId) {
      // When the link contains only a dataset ID, open its latest completed
      // run. This also makes the dashboard's generic Report link useful after
      // a user has already validated the dataset.
      const runs = await listRuns(datasetId);
      if (!Array.isArray(runs)) {
        throw new Error('The run-history response was not a list.');
      }
      const latestRun = sortRunsNewestFirst(runs)[0];
      if (!latestRun) {
        activeRun = null;
        renderNoRuns();
        return;
      }
      selectedRunId = latestRun.runId;
    }

    activeRun = await getRun(selectedRunId);

    // A valid run ID must still belong to the dataset in the URL. Use the same
    // generic message as the API for a missing or unauthorised record.
    if (!activeRun || activeRun.datasetId !== datasetId) {
      showError(results, MESSAGES.notFound);
      return;
    }

    rejectedPage = 1;
    updateReportUrl(activeRun.runId);
    renderRun(activeRun);
    cleanPage = 1;
    await Promise.all([loadRejectedRows(rejectedPage), loadCleanRows(cleanPage)]);
  } catch (error) {
    showError(results, error, { retry: loadReport });
  }
}

function renderNoRuns() {
  results.replaceChildren(
    el(
      'div',
      { class: 'empty-state' },
      el('h2', {}, 'No quality runs yet'),
      el('p', {}, 'Add rules for this dataset, then run them to create your first report.'),
      el('a', { href: pageUrl('rules.html', { datasetId }), class: 'btn btn-secondary' }, 'Review rules')
    )
  );
}

function renderRun(run) {
  const scoreIsValid = typeof run.score === 'number' && Number.isFinite(run.score);
  const isLow = scoreIsValid && run.score < SCORE_WARN_BELOW;
  const scoreHero = el(
    'section',
    { class: isLow ? 'score-hero is-low' : 'score-hero', 'aria-label': 'Quality score' },
    el(
      'div',
      { class: 'score-value' },
      scoreIsValid ? formatScore(run.score) : '—',
      el('span', { class: 'score-unit' }, '%')
    ),
    el(
      'div',
      { class: 'score-meta' },
      el('p', {}, 'Quality score'),
      el('p', { class: 'muted' }, `Run ${formatNumber(run.runId)} · ${formatDate(run.startedAt)}`)
    )
  );

  const stats = el(
    'dl',
    { class: 'stats' },
    stat('Rows checked', run.totalRows),
    stat('Rejected rows', run.failedRows, run.failedRows > 0),
    stat('Rules evaluated', Array.isArray(run.rules) ? run.rules.length : null)
  );

  const rulesHeading = el('h2', {}, 'Rule results');
  const rulesArea = el('div', { id: 'rule-results' });
  renderRuleTable(run, rulesArea);

  const rejectedHeading = el('h2', {}, 'Rejected rows');
  const rejectedIntro = el('p', { class: 'subtitle' }, 'Each entry shows one failed rule on a source row. A row that fails multiple rules can appear more than once.');
  const rejectedArea = el('div', { id: 'rejected-results', 'aria-live': 'polite' },
    el('p', { class: 'empty-state' }, `${formatNumber(run.failedRows)} distinct source rows were rejected in this run.`));

  const downloads = buildDownloads(run);

  const cleanHeading = el('h2', {}, 'Clean rows');
  const cleanIntro = el('p', { class: 'subtitle' }, 'Rows that passed every rule in this run. This is what the clean CSV download contains.');
  const cleanArea = el('div', { id: 'clean-results', 'aria-live': 'polite' });

  results.replaceChildren(
    scoreHero, stats, downloads,
    rulesHeading, rulesArea,
    rejectedHeading, rejectedIntro, rejectedArea,
    cleanHeading, cleanIntro, cleanArea
  );
  // Keep a reference to the current rejected and clean sections for page changes.
  loadRejectedRows.area = rejectedArea;
  loadCleanRows.area = cleanArea;
}

/** Two download buttons: the clean data as CSV and the report as PDF. */
function buildDownloads(run) {
  const csvButton = el('button', { type: 'button', class: 'btn btn-secondary' }, 'Download clean CSV');
  const pdfButton = el('button', { type: 'button', class: 'btn btn-secondary' }, 'Download PDF report');
  const alert = el('div', { 'aria-live': 'polite' });

  csvButton.addEventListener('click', () => runDownload(csvButton, 'Preparing CSV…', alert, () => downloadCleanCsv(run.runId)));
  pdfButton.addEventListener('click', () => runDownload(pdfButton, 'Preparing PDF…', alert, () => downloadReportPdf(run.runId)));

  return el(
    'section',
    { class: 'downloads', 'aria-label': 'Downloads' },
    el('div', { class: 'actions' }, csvButton, pdfButton),
    alert
  );
}

async function runDownload(button, busyText, alert, download) {
  alert.replaceChildren();
  setBusy(button, true, busyText);
  try {
    await download();
  } catch (error) {
    showError(alert, error);
  } finally {
    setBusy(button, false);
  }
}

async function loadCleanRows(page) {
  const area = loadCleanRows.area;
  if (!area || !activeRun) return;
  showLoading(area, 'Loading clean rows…');

  try {
    const response = await getClean(activeRun.runId, page, REJECTED_PAGE_SIZE);
    if (!response || !Array.isArray(response.rows) || !Array.isArray(response.columns)
        || !Number.isSafeInteger(response.page) || response.page < 1
        || !Number.isSafeInteger(response.pageSize) || response.pageSize < 1
        || !Number.isSafeInteger(response.total) || response.total < 0) {
      throw new Error('The clean-rows response is not in the expected format. Check the API contract with the backend team.');
    }

    // One table column per CSV column; values are shown as plain text.
    const columns = [
      { label: 'Row number', value: (row) => formatNumber(row.rowNumber), numeric: true },
      ...response.columns.map((name, index) => ({
        label: name,
        value: (row) => (Array.isArray(row.values) ? row.values[index] ?? '' : ''),
      })),
    ];
    const table = buildTable({
      caption: 'Clean rows',
      columns,
      rows: response.rows,
      emptyMessage: 'No rows passed every rule in this run.',
    });

    const totalPages = Math.max(1, Math.ceil(response.total / response.pageSize));
    const previous = el('button', { type: 'button', class: 'btn btn-secondary btn-small' }, 'Previous');
    const next = el('button', { type: 'button', class: 'btn btn-secondary btn-small' }, 'Next');
    previous.disabled = response.page <= 1;
    next.disabled = response.page >= totalPages;
    previous.addEventListener('click', () => {
      cleanPage = Math.max(1, response.page - 1);
      loadCleanRows(cleanPage);
    });
    next.addEventListener('click', () => {
      cleanPage = Math.min(totalPages, response.page + 1);
      loadCleanRows(cleanPage);
    });
    const pageStatus = el(
      'p',
      { class: 'page-status', role: 'status' },
      `Page ${formatNumber(response.page)} of ${formatNumber(totalPages)} · ${formatNumber(response.total)} clean rows`
    );
    const pagination = el('nav', { class: 'pagination', 'aria-label': 'Clean rows pages' }, previous, pageStatus, next);

    area.replaceChildren(table, pagination);
  } catch (error) {
    showError(area, error, { retry: () => loadCleanRows(page) });
  }
}

function renderRuleTable(run, container) {
  if (!Array.isArray(run.rules)) {
    showError(container, 'The run response does not contain a rule results list. Check the API contract with the backend team.');
    return;
  }

  const table = buildTable({
    caption: 'Results by rule',
    columns: [
      { label: 'Rule', value: (row) => RULE_TYPES[row.type] ?? row.type },
      { label: 'Column', value: (row) => row.column },
      { label: 'Passed', value: (row) => formatNumber(row.passed), numeric: true },
      {
        label: 'Failed',
        numeric: true,
        render: (row) => el('span', { class: row.failed > 0 ? 'cell-fail' : null }, formatNumber(row.failed)),
      },
      {
        label: 'Share failed',
        render: (row) => failureShare(row.failed, run.totalRows),
      },
    ],
    rows: run.rules,
    emptyMessage: 'This run did not return any rule results.',
  });
  container.replaceChildren(table);
}

function failureShare(failed, totalRows) {
  const label = formatPercent(failed, totalRows);
  const bar = el('span', { class: 'meter-bar' });
  if (typeof failed === 'number' && typeof totalRows === 'number' && totalRows > 0) {
    // This width is only a visual representation of the failed-row share.
    // It is not related to the quality score formula.
    const width = Math.max(0, Math.min(100, (failed / totalRows) * 100));
    bar.style.width = `${width}%`;
  }
  return el('span', {}, label, el('span', { class: 'meter', 'aria-hidden': 'true' }, bar));
}

function stat(label, value, warning = false) {
  return el(
    'div',
    { class: warning ? 'is-fail' : null },
    el('dt', {}, label),
    el('dd', {}, value === null || value === undefined ? '—' : formatNumber(value))
  );
}

async function loadRejectedRows(page) {
  const area = loadRejectedRows.area;
  if (!area || !activeRun) return;
  showLoading(area, 'Loading rejected rows…');

  try {
    const response = await getRejected(activeRun.runId, page, REJECTED_PAGE_SIZE);
    if (!response || !Array.isArray(response.rows)
        || !Number.isSafeInteger(response.page) || response.page < 1
        || !Number.isSafeInteger(response.pageSize) || response.pageSize < 1
        || !Number.isSafeInteger(response.total) || response.total < 0) {
      throw new Error('The rejected-rows response is not in the expected format. Check the API contract with the backend team.');
    }

    const table = buildTable({
      caption: 'Rejected rows',
      columns: [
        { label: 'Row number', value: (row) => formatNumber(row.rowNumber), numeric: true },
        { label: 'Rule ID', value: (row) => formatNumber(row.ruleId), numeric: true },
        { label: 'Column', value: (row) => row.column },
        { label: 'Value', value: (row) => row.value },
        { label: 'Reason', value: (row) => row.reason },
      ],
      rows: response.rows,
      emptyMessage: 'No rejected rows were returned for this run.',
    });

    const totalPages = Math.max(1, Math.ceil(response.total / response.pageSize));
    const pagination = buildPagination(response.page, totalPages, response.total);
    area.replaceChildren(table, pagination);
  } catch (error) {
    showError(area, error, { retry: () => loadRejectedRows(page) });
  }
}

function buildPagination(page, totalPages, totalRows) {
  const previous = el('button', { type: 'button', class: 'btn btn-secondary btn-small' }, 'Previous');
  const next = el('button', { type: 'button', class: 'btn btn-secondary btn-small' }, 'Next');
  previous.disabled = page <= 1;
  next.disabled = page >= totalPages;
  previous.addEventListener('click', () => {
    rejectedPage = Math.max(1, page - 1);
    loadRejectedRows(rejectedPage);
  });
  next.addEventListener('click', () => {
    rejectedPage = Math.min(totalPages, page + 1);
    loadRejectedRows(rejectedPage);
  });

  const pageStatus = el(
    'p',
    { class: 'page-status', role: 'status' },
    `Page ${formatNumber(page)} of ${formatNumber(totalPages)} · ${formatNumber(totalRows)} rejected entries`
  );
  return el('nav', { class: 'pagination', 'aria-label': 'Rejected rows pages' }, previous, pageStatus, next);
}

async function runRules() {
  if (!datasetId) return;
  actionAlert.replaceChildren();
  setBusy(runButton, true, 'Running rules…');
  try {
    const run = await startRun(datasetId);
    if (!run || !Number.isSafeInteger(run.runId) || run.runId <= 0
        || run.status !== 'COMPLETED' || !Array.isArray(run.rules)) {
      throw new Error('The server did not return a completed validation report.');
    }
    activeRun = run;
    rejectedPage = 1;
    updateReportUrl(run.runId);
    renderRun(run);
    setBusy(runButton, false);
    cleanPage = 1;
    await Promise.all([loadRejectedRows(rejectedPage), loadCleanRows(cleanPage)]);
  } catch (error) {
    setBusy(runButton, false);
    showError(actionAlert, error);
  }
}



/** Keep the completed run ID in the address bar so refresh reopens this run. */
function updateReportUrl(selectedRunId) {
  history.replaceState(
    null,
    '',
    pageUrl('report.html', { datasetId, runId: selectedRunId })
  );
}

/** Returns a copy of the run list, newest first, with ID as a tie-breaker. */
function sortRunsNewestFirst(runs) {
  return runs.slice().sort((a, b) => {
    const aTime = Date.parse(a.startedAt);
    const bTime = Date.parse(b.startedAt);
    if (Number.isFinite(aTime) && Number.isFinite(bTime) && aTime !== bTime) {
      return bTime - aTime;
    }
    return Number(b.runId) - Number(a.runId);
  });
}
