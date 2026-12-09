/**
 * js/pages/profile.js
 * ---------------------------------------------------------------------------
 * Retrieves and displays the server's profile statistics for one dataset.
 * Column names and min/max values are untrusted CSV-derived text and are
 * therefore placed in the page through the safe DOM helpers.
 */
import { getProfile } from '../api.js';
import {
  el,
  buildTable,
  showLoading,
  showError,
  formatNumber,
  getIdFromQuery,
  setTitle,
} from '../dom.js';
import { initLayout, datasetNav } from '../layout.js';

await initLayout();
setTitle('Dataset profile');

const datasetId = getIdFromQuery('datasetId');
const main = document.getElementById('main');
const title = el('h1', { id: 'page-title' }, 'Dataset profile');
const subtitle = el('p', { class: 'subtitle' }, 'Column statistics calculated for this dataset.');
const navigation = el('div');
const results = el('div', { 'aria-live': 'polite' });

main.replaceChildren(
  el('section', {},
    el('div', { class: 'page-header' }, el('div', {}, title, subtitle)),
    navigation,
    results
  )
);

await loadProfile();

async function loadProfile() {
  if (datasetId === null) {
    showError(
      results,
      'This dataset link is not valid. Go back to your datasets and open the profile again.'
    );
    return;
  }

  showLoading(results, 'Loading dataset profile…');

  try {
    const profile = await getProfile(datasetId);

    if (!profile || profile.datasetId !== datasetId) {
      showError(results, 'Not found, or you do not have access to it. Check the link, or go back to your datasets.');
      return;
    }

    if (!Array.isArray(profile.columns)) {
      throw new Error('The profile response does not contain a columns list. Check the API contract with the backend team.');
    }

    title.textContent = profile.name
      ? `Profile: ${profile.name}`
      : 'Dataset profile';

    subtitle.textContent = `${formatNumber(profile.rowCount)} rows · Column statistics`;
    navigation.replaceChildren(datasetNav(datasetId));

    const table = buildTable({
      caption: 'Column profile',
      columns: [
        {
          label: 'Column',
          rowHeader: true,
          value: (column) => column.name,
        },
        {
          label: 'Type',
          value: (column) => column.type,
        },
        {
          label: 'Null values',
          numeric: true,
          value: (column) => column.nullCount,
        },
        {
          label: 'Distinct values',
          numeric: true,
          value: (column) => column.distinctCount,
        },
        {
          label: 'Minimum',
          value: (column) => column.min,
        },
        {
          label: 'Maximum',
          value: (column) => column.max,
        },
      ],
      rows: profile.columns,
      emptyMessage: 'No column statistics are available for this dataset yet.',
    });

    const summary = el(
      'dl',
      { class: 'stats profile-stats' },
      el('div', {}, el('dt', {}, 'Rows'), el('dd', {}, formatNumber(profile.rowCount))),
      el('div', {}, el('dt', {}, 'Columns'), el('dd', {}, formatNumber(profile.columns.length)))
    );

    results.replaceChildren(summary, table);
  } catch (error) {
    showError(results, error, { retry: loadProfile });
  }
}
