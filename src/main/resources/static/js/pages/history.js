/**
 * js/pages/history.js
 * ---------------------------------------------------------------------------
 * Shows scores over time for one dataset, with a chart and a semantic run
 * table. The score values come from the API and are not recalculated here.
 */
import { listDatasets, listRuns, MESSAGES } from '../api.js';
import { SCORE_WARN_BELOW } from '../config.js';
import { createLineChart } from '../chart.js';
import {
  el,
  buildTable,
  showLoading,
  showError,
  formatNumber,
  formatScore,
  timeEl,
  getIdFromQuery,
  pageUrl,
  setTitle,
} from '../dom.js';
import { initLayout, datasetNav } from '../layout.js';

const main = document.getElementById('main');
await initLayout();
setTitle('Run history');

const datasetId = getIdFromQuery('datasetId');
const headerTitle = el('h1', { id: 'page-title' }, 'Run history');
const subtitle = el('p', { class: 'subtitle' }, 'Track quality scores across previous runs.');
const header = el('div', { class: 'page-header' }, el('div', {}, headerTitle, subtitle));
const navigation = el('div');
const results = el('div', { id: 'history-results', 'aria-live': 'polite' });
main.replaceChildren(header, navigation, results);

await loadHistory();

async function loadHistory() {
  if (datasetId === null) {
    showError(results, 'This history link is not valid. Go back to your datasets and open the history page again.');
    return;
  }

  showLoading(results, 'Loading run history…');
  try {
    const [datasets, runs] = await Promise.all([listDatasets(), listRuns(datasetId)]);
    if (!Array.isArray(datasets) || !Array.isArray(runs)) {
      throw new Error('The server response did not match the expected API format. Check the API contract with the backend team.');
    }

    const dataset = datasets.find((item) => item.id === datasetId);
    if (!dataset) {
      showError(results, MESSAGES.notFound);
      return;
    }

    headerTitle.textContent = `Run history: ${dataset.name}`;
    navigation.replaceChildren(datasetNav(datasetId));

    const chronologicalRuns = sortRuns(runs);
    const newestFirst = chronologicalRuns.slice().reverse();

    const chart = createLineChart({
      points: chronologicalRuns,
      title: `Quality score history for ${dataset.name}`,
      description: `Quality scores for ${formatNumber(chronologicalRuns.length)} runs, shown in date order. The vertical scale runs from 0 to 100.`,
      threshold: SCORE_WARN_BELOW,
    });

    const table = buildTable({
      caption: 'Previous runs',
      columns: [
        {
          label: 'Run',
          rowHeader: true,
          render: (run) => el('a', { href: pageUrl('report.html', { datasetId, runId: run.runId }) }, `Run ${formatNumber(run.runId)}`),
        },
        { label: 'Date', render: (run) => timeEl(run.startedAt) },
        {
          label: 'Quality score',
          numeric: true,
          render: (run) => scoreCell(run.score),
        },
      ],
      rows: newestFirst,
      emptyMessage: 'No runs yet. Add rules and run them to start building a history.',
    });

    const chartSection = el(
      'section',
      { 'aria-labelledby': 'trend-heading' },
      el('h2', { id: 'trend-heading' }, 'Score trend'),
      chart
    );
    const tableSection = el(
      'section',
      { 'aria-labelledby': 'runs-heading' },
      el('h2', { id: 'runs-heading' }, 'Previous runs'),
      table
    );

    results.replaceChildren(chartSection, tableSection);
  } catch (error) {
    showError(results, error, { retry: loadHistory });
  }
}

function scoreCell(score) {
  if (typeof score !== 'number' || !Number.isFinite(score)) {
    return el('span', { class: 'muted' }, '—');
  }
  const low = score < SCORE_WARN_BELOW;
  return el('span', { class: low ? 'score-inline is-low' : 'score-inline' }, `${formatScore(score)}%`);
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
