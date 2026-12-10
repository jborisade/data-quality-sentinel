/**
 * js/pages/index.js
 * ---------------------------------------------------------------------------
 * Dashboard: lists the signed-in user's datasets, their latest server-supplied
 * score, and a small trend line for recent runs.
 */
import { ApiError, listDatasets, listRuns } from '../api.js';
import { createSparkline } from '../chart.js';
import {
  el,
  buildTable,
  showLoading,
  showError,
  formatNumber,
  formatScore,
  pageUrl,
  setTitle,
} from '../dom.js';
import { SCORE_WARN_BELOW } from '../config.js';
import { initLayout } from '../layout.js';

const main = document.getElementById('main');

let ascending = true;
const qualityFilter = el(
  'select',
  { class: 'btn quality-filter', 'aria-label': 'Filter by quality' },
  el('option', { value: 'all' }, 'All datasets'),
  el('option', { value: 'good' }, 'Good quality'),
  el('option', { value: 'low' }, 'Needs attention'),
  el('option', { value: 'unscored' }, 'Not yet scored')
);

const sortButton = el(
  'button',
  { class: 'btn', type: 'button' },
  'Sort Z-A'
);

await initLayout();
setTitle('Datasets');

const content = el('section', { 'aria-labelledby': 'page-title' });
const header = el(
  'div',
  { class: 'page-header' },
  el(
    'div',
    {},
    el('h1', { id: 'page-title' }, 'Datasets'),
    el('p', { class: 'subtitle' }, 'Upload a CSV or open a dataset to review its quality.')
  ),
el(
  'div',
  { class: 'actions' },
  qualityFilter,
  sortButton,
  el('a', { class: 'btn', href: 'upload.html' }, 'Upload CSV')
)
);
const results = el('div', { id: 'dataset-results', 'aria-live': 'polite' });
const summary = el('div', { class: 'dashboard-summary' });
content.append(header, summary, results);
main.replaceChildren(content);

await loadDatasets();

async function loadDatasets() {
  showLoading(results, 'Loading datasets…');
  try {
    const datasets = await listDatasets();
    if (!Array.isArray(datasets)) throw new Error('The datasets response was not a list.');
    const totalDatasets = datasets.length;

const totalRows = datasets.reduce(
  (total, dataset) => total + dataset.rowCount, 0
);

const scoredDatasets = datasets.filter(
  dataset => Number.isFinite(dataset.latestScore)
);

const averageScore = scoredDatasets.length > 0
  ? scoredDatasets.reduce(
      (total, dataset) => total + dataset.latestScore, 0
    ) / scoredDatasets.length
  : null;

const unscoredDatasets = totalDatasets - scoredDatasets.length;
summary.replaceChildren(
  createSummaryCard('Total datasets', formatNumber(totalDatasets)),
  createSummaryCard('Total rows', formatNumber(totalRows)),
  createSummaryCard(
    'Average quality score',
    averageScore === null ? 'N/A' : averageScore.toFixed(1) + '%'
  ),
  createSummaryCard('Not yet scored', formatNumber(unscoredDatasets))
);
    if (datasets.length === 0) {
      results.replaceChildren(
        el(
          'div',
          { class: 'empty-state' },
          el('h2', {}, 'No datasets yet'),
          el('p', {}, 'Upload your first CSV to start profiling data and checking its quality.'),
          el('a', { class: 'btn', href: 'upload.html' }, 'Upload your first CSV')
        )
      );
      return;
    }

    // Runs provide the sparkline and the run ID for the report link. The API
    // contract does not promise an ordering, so sort by timestamp here.
    const rows = await Promise.all(
      datasets.map(async (dataset) => {
        // History is loaded separately from dataset metadata. If the dataset
        // is deleted between these two requests, keep the dashboard usable.
        let runs = [];
        try {
          runs = await listRuns(dataset.id);
        } catch (error) {
          if (!(error instanceof ApiError) || error.status !== 404) throw error;
        }
        const orderedRuns = sortRuns(Array.isArray(runs) ? runs : []);
        const latestRun = orderedRuns.length ? orderedRuns[orderedRuns.length - 1] : null;
        return { ...dataset, runs: orderedRuns, latestRun };
      })
    );

    function renderTable() {
      const filteredRows = rows.filter(dataset => {
  const score = dataset.latestScore;
  const selected = qualityFilter.value;

  if (selected === 'good') {
    return Number.isFinite(score) && score >= SCORE_WARN_BELOW;
  }

  if (selected === 'low') {
    return Number.isFinite(score) && score < SCORE_WARN_BELOW;
  }

  if (selected === 'unscored') {
    return !Number.isFinite(score);
  }

  return true;
});
  filteredRows.sort((a, b) => {
    return ascending
      ? a.name.localeCompare(b.name, undefined, { sensitivity: 'base' })
      : b.name.localeCompare(a.name, undefined, { sensitivity: 'base' });
  });

  const table = buildTable({
      caption: 'Your datasets',
      columns: [
        {
          label: 'Dataset',
          rowHeader: true,
          render: (row) => el('a', { href: pageUrl('profile.html', { datasetId: row.id }) }, row.name),
        },
        { label: 'Rows', value: (row) => formatNumber(row.rowCount), numeric: true },
        {
          label: 'Latest score',
          numeric: true,
          render: (row) => scoreCell(row.latestScore),
        },
        {
          label: 'Trend',
          render: (row) => createSparkline(
            row.runs.slice(-8),
            `Recent quality score trend for ${row.name}`
          ),
        },
        {
          label: 'Actions',
          render: (row) => datasetActions(row),
        },
      ],
      rows: filteredRows,
      emptyMessage: 'No datasets yet. Upload a CSV to begin.',
    });

      results.replaceChildren(table);
}

sortButton.onclick = () => {
  ascending = !ascending;
  sortButton.textContent = ascending ? 'Sort Z-A' : 'Sort A-Z';
  renderTable();
};

qualityFilter.onchange = () => {
  renderTable();
};

renderTable();
} catch (error) {
    console.error(error);
    showError(results, error, { retry: loadDatasets });
  }
}

function scoreCell(score) {
  if (typeof score !== 'number' || !Number.isFinite(score)) {
    return el('span', { class: 'muted' }, 'No runs yet');
  }
  const low = score < SCORE_WARN_BELOW;
  return el('span', { class: low ? 'score-inline is-low' : 'score-inline' }, `${formatScore(score)}%`);
}

function datasetActions(dataset) {
  const reportUrl = dataset.latestRun
    ? pageUrl('report.html', { datasetId: dataset.id, runId: dataset.latestRun.runId })
    : pageUrl('report.html', { datasetId: dataset.id });

  return el(
    'div',
    { class: 'actions' },
    el('a', { href: pageUrl('profile.html', { datasetId: dataset.id }) }, 'Profile'),
    el('a', { href: pageUrl('rules.html', { datasetId: dataset.id }) }, 'Rules'),
    el('a', { href: reportUrl }, 'Report'),
    el('a', { href: pageUrl('history.html', { datasetId: dataset.id }) }, 'History')
  );
}

function sortRuns(runs) {
  return runs.slice().sort((a, b) => {
    const aTime = Date.parse(a.startedAt);
    const bTime = Date.parse(b.startedAt);
    if (!Number.isFinite(aTime) && !Number.isFinite(bTime)) return 0;
    if (!Number.isFinite(aTime)) return -1;
    if (!Number.isFinite(bTime)) return 1;
    return aTime - bTime;
  });
}
function createSummaryCard(label, value) {
  return el(
    'div',
    { class: 'summary-card' },
    el('p', { class: 'summary-label' }, label),
    el('h2', { class: 'summary-value' }, value)
  );
}