/**
 * js/pages/rules.js
 * ---------------------------------------------------------------------------
 * Lists and creates the fixed quality-rule types. The form sends
 * only the agreed { type, column, params } shape. The backend must validate
 * every value and confirm that any referenced dataset belongs to this user.
 */
import {
  createRule,
  deleteRule,
  getProfile,
  listDatasets,
  listRules,
  MESSAGES,
} from '../api.js';
import {
  DATA_TYPES,
  DATE_STYLES,
  FORMATS,
  MAX_ALLOWED_VALUE_LENGTH,
  MAX_ALLOWED_VALUES,
  MAX_REGEX_LENGTH,
  OPERATORS,
  PATTERNS,
  RULE_TYPES,
} from '../config.js';
import {
  el,
  buildTable,
  showLoading,
  showError,
  showMessage,
  setBusy,
  formatNumber,
  getIdFromQuery,
  setTitle,
} from '../dom.js';
import { initLayout, datasetNav } from '../layout.js';

await initLayout();
setTitle('Quality rules');

const datasetId = getIdFromQuery('datasetId');
const main = document.getElementById('main');
const title = el('h1', { id: 'page-title' }, 'Quality rules');
const subtitle = el('p', { class: 'subtitle' }, 'Define checks for the columns in this dataset.');
const navigation = el('div');
const results = el('div', { 'aria-live': 'polite' });

main.replaceChildren(
  el('section', {},
    el('div', { class: 'page-header' }, el('div', {}, title, subtitle)),
    navigation,
    results
  )
);

let profile = null;
let datasets = [];
let rules = [];
let ruleListArea = null;
let formAlert = null;
let rulesArea = null;
let referenceRequestNumber = 0;

await loadPage();

async function loadPage() {
  if (datasetId === null) {
    showError(
      results,
      'This dataset link is not valid. Go back to your datasets and open the Rules page again.'
    );
    return;
  }

  showLoading(results, 'Loading dataset rules…');

  try {
    const responses = await Promise.all([
      getProfile(datasetId),
      listRules(datasetId),
      listDatasets(),
    ]);

    profile = responses[0];
    rules = responses[1];
    datasets = responses[2];

    if (!profile || profile.datasetId !== datasetId) {
      showError(results, MESSAGES.notFound);
      return;
    }

    if (!Array.isArray(profile.columns) || !Array.isArray(rules) || !Array.isArray(datasets)) {
      throw new Error('The server response does not match the API contract. Check the response shapes with the backend team.');
    }

    title.textContent = `Rules: ${profile.name}`;
    subtitle.textContent = `${formatNumber(rules.length)} active rules · ${formatNumber(profile.columns.length)} columns`;
    navigation.replaceChildren(datasetNav(datasetId));

    formAlert = el('div', { 'aria-live': 'polite' });
    ruleListArea = el('div', { id: 'rule-list', 'aria-live': 'polite' });
    rulesArea = el('div', { class: 'rules-layout' });

    const formSection = buildRuleForm();
    const listSection = el(
      'section',
      { 'aria-labelledby': 'existing-rules-heading' },
      el('h2', { id: 'existing-rules-heading' }, 'Existing rules'),
      el('p', { class: 'hint' }, 'Rules are saved to your account. You can archive a rule if it is no longer needed; past reports are retained.'),
      ruleListArea
    );

    rulesArea.append(formSection, listSection);
    results.replaceChildren(rulesArea);
    renderRuleList();
  } catch (error) {
    showError(results, error, { retry: loadPage });
  }
}

function buildRuleForm() {
  const typeSelect = el('select', {
    id: 'rule-type',
    name: 'type',
    required: true,
  });

  for (const [value, label] of Object.entries(RULE_TYPES)) {
    typeSelect.append(el('option', { value }, label));
  }

  const columnSelect = el('select', {
    id: 'rule-column',
    name: 'column',
    required: true,
  });

  if (profile.columns.length === 0) {
    columnSelect.append(el('option', { value: '' }, 'No columns available'));
    columnSelect.disabled = true;
  } else {
    columnSelect.append(el('option', { value: '' }, 'Choose a column'));
    for (const column of profile.columns) {
      columnSelect.append(el('option', { value: column.name }, column.name));
    }
  }

  const parameters = el('div', { id: 'rule-parameters', class: 'rule-parameters' });
  const submit = el('button', { type: 'submit', class: 'btn' }, 'Add rule');
  const form = el(
    'form',
    { class: 'form rule-form' },
    makeField('Rule type', typeSelect),
    makeField('Column', columnSelect),
    parameters,
    formAlert,
    el('div', { class: 'form-actions' }, submit)
  );

  typeSelect.addEventListener('change', () => renderParameters(typeSelect.value, parameters));
  form.addEventListener('submit', (event) => handleCreateRule(event, form, typeSelect, columnSelect, parameters, submit));

  renderParameters(typeSelect.value, parameters);

  return el(
    'section',
    { 'aria-labelledby': 'add-rule-heading' },
    el('h2', { id: 'add-rule-heading' }, 'Add a rule'),
    el('p', { class: 'subtitle' }, 'Choose a rule type and the column it should check.'),
    form
  );
}

function renderParameters(type, container) {
  referenceRequestNumber += 1;
  container.replaceChildren();

  if (type === 'RANGE') {
    const min = el('input', {
      id: 'range-min',
      name: 'min',
      type: 'number',
      step: 'any',
      required: true,
      value: '0',
    });
    const max = el('input', {
      id: 'range-max',
      name: 'max',
      type: 'number',
      step: 'any',
      required: true,
      value: '120',
    });

    container.append(
      makeField('Minimum value', min),
      makeField('Maximum value', max)
    );
    return;
  }

  if (type === 'DATE_RANGE') {
    const minDate = el('input', {
      id: 'date-range-min',
      name: 'minDate',
      type: 'date',
      required: true,
    });
    const maxDate = el('input', {
      id: 'date-range-max',
      name: 'maxDate',
      type: 'date',
      required: true,
    });

    container.append(
      makeField('Earliest allowed date (inclusive)', minDate, 'Enter a real date. Dates use YYYY-MM-DD.'),
      makeField('Latest allowed date (inclusive)', maxDate, 'The latest date must not be earlier than the earliest date.')
    );
    return;
  }

  if (type === 'FORMAT') {
    const format = el('select', {
      id: 'rule-format',
      name: 'format',
      required: true,
    });

    for (const [value, label] of Object.entries(FORMATS)) {
      format.append(el('option', { value }, label));
    }

    container.append(makeField('Format', format));
    return;
  }

  if (type === 'FOREIGN_KEY') {
    const referenceDatasets = datasets.filter((dataset) => dataset.id !== datasetId);
    const datasetSelect = el('select', {
      id: 'reference-dataset',
      name: 'refDatasetId',
      required: true,
    });
    const columnSelect = el('select', {
      id: 'reference-column',
      name: 'refColumn',
      required: true,
      disabled: true,
    });
    const referenceStatus = el('p', { class: 'hint', id: 'reference-status', role: 'status' });

    datasetSelect.append(el('option', { value: '' }, 'Choose a reference dataset'));
    for (const dataset of referenceDatasets) {
      datasetSelect.append(el('option', { value: dataset.id }, dataset.name));
    }
    columnSelect.append(el('option', { value: '' }, 'Choose a reference column'));

    if (referenceDatasets.length === 0) {
      datasetSelect.disabled = true;
      referenceStatus.textContent = 'Upload another dataset before creating a foreign-key rule.';
    } else {
      referenceStatus.textContent = 'Choose another dataset to load its columns.';
    }

    datasetSelect.addEventListener('change', () => {
      loadReferenceColumns(datasetSelect.value, columnSelect, referenceStatus);
    });

    container.append(
      makeField('Reference dataset', datasetSelect),
      makeField('Reference column', columnSelect),
      referenceStatus
    );
    return;
  }

  if (type === 'DATA_TYPE') {
    container.append(makeField('Values must be', makeSelect('data-type', 'dataType', DATA_TYPES)));
    return;
  }

  if (type === 'LENGTH') {
    const minLength = el('input', { id: 'length-min', name: 'minLength', type: 'number', min: '0', step: '1' });
    const maxLength = el('input', { id: 'length-max', name: 'maxLength', type: 'number', min: '1', step: '1' });
    container.append(
      makeField('Minimum length', minLength, 'Leave blank for no minimum.'),
      makeField('Maximum length', maxLength, 'Leave blank for no maximum. Fill in at least one box.')
    );
    return;
  }

  if (type === 'PATTERN') {
    const patternSelect = makeSelect('pattern-name', 'pattern', PATTERNS);
    const regex = el('input', {
      id: 'pattern-regex',
      name: 'regex',
      type: 'text',
      maxlength: String(MAX_REGEX_LENGTH),
      placeholder: '[A-Z]{3}[0-9]{2}',
    });
    const regexField = makeField('Custom pattern (regex)', regex, 'The whole value must match.');
    // Only show the regex box when CUSTOM is picked
    const toggleRegex = () => {
      const custom = patternSelect.value === 'CUSTOM';
      regexField.hidden = !custom;
      regex.required = custom;
    };
    patternSelect.addEventListener('change', toggleRegex);
    toggleRegex();
    container.append(makeField('Pattern', patternSelect), regexField);
    return;
  }

  if (type === 'ALLOWED_VALUES') {
    const values = el('textarea', { id: 'allowed-values', name: 'values', rows: '4', required: true });
    container.append(
      makeField('Allowed values', values, `One value per line, up to ${MAX_ALLOWED_VALUES}. Case and extra spaces are ignored.`)
    );
    return;
  }

  if (type === 'DATE') {
    const notInFuture = el('input', { id: 'date-not-future', name: 'notInFuture', type: 'checkbox' });
    container.append(
      makeField('Date layout', makeSelect('date-style', 'format', DATE_STYLES)),
      el('div', { class: 'field' },
        el('label', { for: 'date-not-future' }, notInFuture, ' Dates must not be in the future'))
    );
    return;
  }

  if (type === 'CROSS_COLUMN') {
    const otherColumn = el('select', { id: 'other-column', name: 'otherColumn', required: true });
    otherColumn.append(el('option', { value: '' }, 'Choose the other column'));
    for (const column of profile.columns) {
      otherColumn.append(el('option', { value: column.name }, column.name));
    }
    container.append(
      makeField('This column', makeSelect('cross-operator', 'operator', OPERATORS)),
      makeField('Other column', otherColumn, 'Works with numbers and YYYY-MM-DD dates.')
    );
    return;
  }

  if (type === 'NOT_NULL' || type === 'UNIQUE') {
    container.append(
      el('p', { class: 'hint' },
        type === 'NOT_NULL'
          ? 'Fails when a row has a missing value in the selected column.'
          : 'Fails when a value appears more than once in the selected column.'
      )
    );
  }
}

async function loadReferenceColumns(value, columnSelect, status) {
  const requestNumber = ++referenceRequestNumber;
  const refDatasetId = Number(value);

  columnSelect.disabled = true;
  columnSelect.replaceChildren(el('option', { value: '' }, 'Loading columns…'));

  if (!Number.isSafeInteger(refDatasetId) || refDatasetId <= 0) {
    columnSelect.replaceChildren(el('option', { value: '' }, 'Choose a reference column'));
    status.textContent = 'Choose a reference dataset to load its columns.';
    return;
  }

  status.textContent = 'Loading reference columns…';

  try {
    const referenceProfile = await getProfile(refDatasetId);

    // Ignore a slow response if the user has selected a different dataset.
    if (requestNumber !== referenceRequestNumber) return;

    if (!referenceProfile || referenceProfile.datasetId !== refDatasetId || !Array.isArray(referenceProfile.columns)) {
      throw new Error('The reference profile response is not valid. Check the API contract with the backend team.');
    }

    columnSelect.replaceChildren(el('option', { value: '' }, 'Choose a reference column'));
    for (const column of referenceProfile.columns) {
      columnSelect.append(el('option', { value: column.name }, column.name));
    }

    columnSelect.disabled = referenceProfile.columns.length === 0;
    status.textContent = referenceProfile.columns.length
      ? `${formatNumber(referenceProfile.columns.length)} reference columns available.`
      : 'The selected dataset has no columns.';
  } catch (error) {
    if (requestNumber !== referenceRequestNumber) return;
    columnSelect.replaceChildren(el('option', { value: '' }, 'Could not load columns'));
    status.textContent = error instanceof Error ? error.message : 'Could not load reference columns.';
  }
}

async function handleCreateRule(event, form, typeSelect, columnSelect, parameters, submit) {
  event.preventDefault();
  formAlert.replaceChildren();

  if (!form.reportValidity()) return;

  const type = typeSelect.value;
  const column = columnSelect.value;
  const params = {};

  if (!column) {
    showError(formAlert, 'Choose a column for this rule.');
    columnSelect.focus();
    return;
  }

  if (type === 'RANGE') {
    const minInput = parameters.querySelector('#range-min');
    const maxInput = parameters.querySelector('#range-max');
    const min = Number(minInput.value);
    const max = Number(maxInput.value);

    if (minInput.value.trim() === '' || maxInput.value.trim() === '' || !Number.isFinite(min) || !Number.isFinite(max)) {
      showError(formAlert, 'Enter a valid minimum and maximum number.');
      return;
    }

    if (min > max) {
      showError(formAlert, 'The minimum must be less than or equal to the maximum.');
      minInput.focus();
      return;
    }

    params.min = min;
    params.max = max;
  }

  if (type === 'DATE_RANGE') {
    const minInput = parameters.querySelector('#date-range-min');
    const maxInput = parameters.querySelector('#date-range-max');
    const minDate = minInput.value;
    const maxDate = maxInput.value;

    if (!minDate || !maxDate) {
      showError(formAlert, 'Enter both the earliest and latest allowed dates.');
      return;
    }
    // Native date inputs return canonical YYYY-MM-DD strings, which compare
    // chronologically in lexical order. The backend still validates strictly.
    if (minDate > maxDate) {
      showError(formAlert, 'The earliest date must not be later than the latest date.');
      minInput.focus();
      return;
    }
    params.minDate = minDate;
    params.maxDate = maxDate;
  }

  if (type === 'FORMAT') {
    const formatInput = parameters.querySelector('#rule-format');
    if (!Object.hasOwn(FORMATS, formatInput.value)) {
      showError(formAlert, 'Choose a supported format.');
      formatInput.focus();
      return;
    }
    params.format = formatInput.value;
  }

  if (type === 'FOREIGN_KEY') {
    const refDatasetInput = parameters.querySelector('#reference-dataset');
    const refColumnInput = parameters.querySelector('#reference-column');
    const refDatasetId = Number(refDatasetInput.value);
    const referenceDataset = datasets.find((dataset) => dataset.id === refDatasetId);

    if (!referenceDataset || referenceDataset.id === datasetId || !refColumnInput.value) {
      showError(formAlert, 'Choose another dataset and one of its columns.');
      return;
    }

    params.refDatasetId = refDatasetId;
    params.refColumn = refColumnInput.value;
  }

  if (type === 'DATA_TYPE') {
    params.dataType = parameters.querySelector('#data-type').value;
  }

  if (type === 'LENGTH') {
    const minText = parameters.querySelector('#length-min').value.trim();
    const maxText = parameters.querySelector('#length-max').value.trim();
    const minLength = Number(minText);
    const maxLength = Number(maxText);

    if (minText === '' && maxText === '') {
      showError(formAlert, 'Enter a minimum length, a maximum length, or both.');
      return;
    }
    if ((minText !== '' && !Number.isInteger(minLength)) || (maxText !== '' && !Number.isInteger(maxLength))) {
      showError(formAlert, 'Lengths must be whole numbers.');
      return;
    }
    if (minText !== '' && maxText !== '' && minLength > maxLength) {
      showError(formAlert, 'The minimum length must not be bigger than the maximum length.');
      return;
    }
    // Only send the boxes that were filled in
    if (minText !== '') params.minLength = minLength;
    if (maxText !== '') params.maxLength = maxLength;
  }

  if (type === 'PATTERN') {
    params.pattern = parameters.querySelector('#pattern-name').value;
    if (params.pattern === 'CUSTOM') {
      params.regex = parameters.querySelector('#pattern-regex').value;
    }
  }

  if (type === 'ALLOWED_VALUES') {
    const values = parameters.querySelector('#allowed-values').value
      .split('\n')
      .map((value) => value.trim())
      .filter((value) => value !== '');

    if (values.length === 0 || values.length > MAX_ALLOWED_VALUES) {
      showError(formAlert, `Enter between 1 and ${MAX_ALLOWED_VALUES} allowed values, one per line.`);
      return;
    }
    if (values.some((value) => value.length > MAX_ALLOWED_VALUE_LENGTH)) {
      showError(formAlert, `Each allowed value must be at most ${MAX_ALLOWED_VALUE_LENGTH} characters.`);
      return;
    }
    params.values = values;
  }

  if (type === 'DATE') {
    params.format = parameters.querySelector('#date-style').value;
    params.notInFuture = parameters.querySelector('#date-not-future').checked;
  }

  if (type === 'CROSS_COLUMN') {
    params.operator = parameters.querySelector('#cross-operator').value;
    params.otherColumn = parameters.querySelector('#other-column').value;
    if (params.otherColumn === column) {
      showError(formAlert, 'Compare the column with a different column.');
      return;
    }
  }

  setBusy(submit, true, 'Adding rule…');

  try {
    await createRule(datasetId, { type, column, params });
    showMessage(formAlert, 'Rule added.', 'success');
    await refreshRules();
    form.reset();
    typeSelect.value = 'NOT_NULL';
    renderParameters(typeSelect.value, parameters);
  } catch (error) {
    showError(formAlert, error);
  } finally {
    setBusy(submit, false);
  }
}

async function refreshRules() {
  try {
    const updated = await listRules(datasetId);
    if (!Array.isArray(updated)) {
      throw new Error('The rules response is not a list. Check the API contract with the backend team.');
    }
    rules = updated;
    subtitle.textContent = `${formatNumber(rules.length)} active rules · ${formatNumber(profile.columns.length)} columns`;
    renderRuleList();
  } catch (error) {
    showError(ruleListArea, error, { retry: refreshRules });
  }
}

function renderRuleList() {
  const table = buildTable({
    caption: 'Active quality rules',
    columns: [
      {
        label: 'Rule',
        rowHeader: true,
        value: (rule) => RULE_TYPES[rule.type] ?? rule.type,
      },
      {
        label: 'Column',
        value: (rule) => rule.column,
      },
      {
        label: 'Parameters',
        value: (rule) => describeParams(rule),
      },
      {
        label: 'Action',
        render: (rule) => {
          const button = el('button', {
            type: 'button',
            class: 'btn btn-secondary btn-small',
            'aria-label': `Archive ${RULE_TYPES[rule.type] ?? rule.type} rule for ${rule.column}`,
          }, 'Archive');
          button.addEventListener('click', () => handleDeleteRule(rule, button));
          return button;
        },
      },
    ],
    rows: rules,
    emptyMessage: 'No rules have been added yet. Use the form to create your first rule.',
  });

  ruleListArea.replaceChildren(table);
}

async function handleDeleteRule(rule, button) {
  const label = `${RULE_TYPES[rule.type] ?? rule.type} rule for "${rule.column}"`;
  if (!window.confirm(`Archive this ${label}? It will be hidden from future runs, but past reports will be kept.`)) return;

  setBusy(button, true, 'Archiving…');
  try {
    await deleteRule(rule.id);
    showMessage(formAlert, 'Rule archived.', 'success');
    await refreshRules();
  } catch (error) {
    showError(formAlert, error);
  } finally {
    setBusy(button, false);
  }
}

function describeParams(rule) {
  const params = rule.params ?? {};

  if (rule.type === 'RANGE') {
    return `${params.min} to ${params.max}`;
  }
  if (rule.type === 'DATE_RANGE') {
    return `${params.minDate ?? '—'} to ${params.maxDate ?? '—'}`;
  }
  if (rule.type === 'FORMAT') {
    return FORMATS[params.format] ?? params.format ?? '—';
  }
  if (rule.type === 'DATA_TYPE') {
    return DATA_TYPES[params.dataType] ?? params.dataType ?? '—';
  }
  if (rule.type === 'LENGTH') {
    return `${params.minLength ?? 'any'} to ${params.maxLength ?? 'any'} characters`;
  }
  if (rule.type === 'PATTERN') {
    return params.pattern === 'CUSTOM' ? `Custom: ${params.regex ?? '—'}` : (PATTERNS[params.pattern] ?? params.pattern ?? '—');
  }
  if (rule.type === 'ALLOWED_VALUES') {
    return Array.isArray(params.values) ? params.values.join(', ') : '—';
  }
  if (rule.type === 'DATE') {
    return `${params.format ?? '—'}${params.notInFuture ? ' · not in the future' : ''}`;
  }
  if (rule.type === 'CROSS_COLUMN') {
    return `${OPERATORS[params.operator] ?? params.operator ?? '—'} ${params.otherColumn ?? '—'}`;
  }
  if (rule.type === 'FOREIGN_KEY') {
    const dataset = datasets.find((item) => item.id === params.refDatasetId);
    return `${dataset?.name ?? 'Other dataset'} · ${params.refColumn ?? '—'}`;
  }
  return '—';
}

/** Builds a required dropdown from a { value: label } list. */
function makeSelect(id, name, options) {
  const select = el('select', { id, name, required: true });
  for (const [value, label] of Object.entries(options)) {
    select.append(el('option', { value }, label));
  }
  return select;
}

function makeField(labelText, control, hintText = '') {
  const children = [el('label', { for: control.id }, labelText)];

  if (hintText) {
    children.push(el('span', { class: 'hint', id: `${control.id}-hint` }, hintText));
    control.setAttribute('aria-describedby', `${control.id}-hint`);
  }

  children.push(control);
  return el('div', { class: 'field' }, children);
}
