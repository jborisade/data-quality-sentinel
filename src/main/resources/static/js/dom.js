/**
 * js/dom.js
 * ---------------------------------------------------------------------------
 * Safe helpers for building pages. Everything here creates elements with
 * document.createElement and puts text in with textContent, so data from the
 * server (CSV cells, column names, filenames, error text) is always shown as
 * plain text and can never run as code.
 *
 * Rule for the whole project: never parse strings as HTML. Build elements
 * with el() and put text in with textContent.
 */
import { ApiError, toPositiveId } from './api.js';

// ===========================================================================
// Building elements
// ===========================================================================

/**
 * Creates an element.
 *
 *   el('a', { href: 'index.html', class: 'btn' }, 'Back to datasets')
 *   el('ul', {}, items.map((item) => el('li', {}, item.name)))
 *
 * attrs:
 *   text   -> sets textContent
 *   class  -> sets className
 *   anything else -> setAttribute (true = present, false/null/undefined = skipped)
 * Event handlers (onclick...) and style are refused: use addEventListener,
 * CSS classes, or element.style in JavaScript, which the CSP allows.
 *
 * children: strings, numbers, elements, arrays of these, or null (skipped).
 * Strings become text nodes, so they are never treated as HTML.
 */
export function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [name, value] of Object.entries(attrs ?? {})) {
    if (value === null || value === undefined || value === false) continue;
    if (name === 'text') {
      node.textContent = String(value);
    } else if (name === 'class') {
      node.className = String(value);
    } else if (/^on/i.test(name) || name === 'style' || name === 'srcdoc') {
      throw new Error(`el(): the "${name}" attribute is not allowed. See the comment on el().`);
    } else {
      if ((name === 'href' || name === 'src' || name === 'action') && !isSafeUrl(String(value))) {
        throw new Error(`el(): refused an unsafe URL in "${name}".`);
      }
      node.setAttribute(name, value === true ? '' : String(value));
    }
  }
  appendChildren(node, children);
  return node;
}

/** Same as el(), for SVG elements (they need the SVG namespace). */
export function svgEl(tag, attrs = {}, ...children) {
  const node = document.createElementNS('http://www.w3.org/2000/svg', tag);
  for (const [name, value] of Object.entries(attrs ?? {})) {
    if (value === null || value === undefined || value === false) continue;
    if (name === 'text') {
      node.textContent = String(value);
    } else if (/^on/i.test(name) || name === 'style' || name === 'href' || name === 'xlink:href') {
      throw new Error(`svgEl(): the "${name}" attribute is not allowed.`);
    } else {
      node.setAttribute(name, String(value));
    }
  }
  appendChildren(node, children);
  return node;
}

function appendChildren(parent, children) {
  for (const child of children) {
    if (child === null || child === undefined || child === false) continue;
    if (Array.isArray(child)) {
      appendChildren(parent, child);
    } else if (child instanceof Node) {
      parent.appendChild(child);
    } else {
      parent.appendChild(document.createTextNode(String(child)));
    }
  }
}

/**
 * Allows relative URLs and http(s)/mailto only. Blocks javascript: and data:
 * URLs. Browsers ignore spaces, tabs and newlines inside a scheme
 * ("java\nscript:" still runs), so those are removed before checking.
 */
function isSafeUrl(url) {
  const cleaned = url.replace(/[\u0000- ]/g, '');
  const scheme = /^([a-z][a-z0-9+.-]*):/i.exec(cleaned);
  if (!scheme) return true; // relative URL such as 'report.html?runId=3'
  return ['http', 'https', 'mailto'].includes(scheme[1].toLowerCase());
}

/** Removes everything inside a node. */
export function clear(node) {
  node.replaceChildren();
}

// ===========================================================================
// Tables
// ===========================================================================

/**
 * Builds an accessible table inside a scrollable wrapper, or an empty-state
 * paragraph when there are no rows.
 *
 * columns: [{
 *   label:     header text
 *   value:     row => value shown in the cell (numbers are formatted)
 *   render:    row => element or string (use instead of value for links etc.)
 *   numeric:   true to right-align with tabular numerals
 *   rowHeader: true to make this column the row's header (<th scope="row">)
 * }]
 */
export function buildTable({ caption, columns, rows, emptyMessage = 'Nothing to show yet.', hideCaption = false }) {
  if (!rows || rows.length === 0) {
    return el('p', { class: 'empty-state' }, emptyMessage);
  }

  const headerRow = el(
    'tr',
    {},
    columns.map((column) => el('th', { scope: 'col', class: column.numeric ? 'num' : null }, column.label))
  );

  const bodyRows = rows.map((row) =>
    el(
      'tr',
      {},
      columns.map((column) =>
        el(
          column.rowHeader ? 'th' : 'td',
          { scope: column.rowHeader ? 'row' : null, class: column.numeric ? 'num' : null },
          cellContent(column, row)
        )
      )
    )
  );

  const table = el(
    'table',
    {},
    caption ? el('caption', { class: hideCaption ? 'visually-hidden' : null }, caption) : null,
    el('thead', {}, headerRow),
    el('tbody', {}, bodyRows)
  );

  // tabindex="0" lets keyboard users scroll a wide table sideways; role and
  // aria-label tell screen readers what the scrollable area is.
  return el('div', { class: 'table-wrap', role: 'region', 'aria-label': caption || 'Table', tabindex: '0' }, table);
}

function cellContent(column, row) {
  if (column.render) return column.render(row);
  const value = column.value(row);
  if (value === null || value === undefined) return el('span', { class: 'muted' }, '—');
  // An empty string is a real (missing) value in a CSV, so make it visible.
  if (value === '') return el('span', { class: 'muted' }, '(empty)');
  if (typeof value === 'number') return formatNumber(value);
  return String(value);
}

// ===========================================================================
// Page states: loading, message, error
// ===========================================================================

/** Replaces the container's content with a loading message. */
export function showLoading(container, text = 'Loading…') {
  container.replaceChildren(el('p', { class: 'loading', role: 'status' }, text));
}

/**
 * Replaces the container's content with a message.
 * kind: 'info' (default) | 'success' | 'empty'
 */
export function showMessage(container, message, kind = 'info') {
  const box = el('div', { class: `alert alert-${kind}`, role: 'status' }, el('p', {}, message));
  container.replaceChildren(box);
  return box;
}

/**
 * Replaces the container's content with an error message.
 * error: an ApiError, a string, or any other thrown value.
 * options.retry: a function; adds a "Try again" button that calls it.
 */
export function showError(container, error, { retry } = {}) {
  const box = el('div', { class: 'alert alert-error', role: 'alert' }, el('p', {}, errorMessage(error)));
  if (retry) {
    const button = el('button', { type: 'button', class: 'btn btn-secondary btn-small' }, 'Try again');
    button.addEventListener('click', retry);
    box.append(button);
  }
  container.replaceChildren(box);
  return box;
}

/** Text to show the user for any thrown value. */
export function errorMessage(error) {
  if (error instanceof ApiError) return error.message;
  if (typeof error === 'string') return error;
  // Do not print an arbitrary exception message: it may contain a server
  // response, SQL detail or a value originating in an uploaded CSV.
  const errorType = error instanceof Error ? error.constructor?.name || 'Error' : typeof error;
  console.error('[sentinel] unexpected error type:', errorType);
  return 'Something on this page broke. Reload the page. If it happens again, tell the team.';
}

/**
 * Disables a button while work is in progress and changes its label.
 *   setBusy(button, true, 'Uploading…')  then later  setBusy(button, false)
 */
const originalLabels = new WeakMap();
export function setBusy(button, busy, busyLabel) {
  if (busy) {
    if (!originalLabels.has(button)) originalLabels.set(button, button.textContent);
    if (busyLabel) button.textContent = busyLabel;
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
  } else {
    if (originalLabels.has(button)) button.textContent = originalLabels.get(button);
    originalLabels.delete(button);
    button.disabled = false;
    button.removeAttribute('aria-busy');
  }
}

/** Sets the browser tab title. */
export function setTitle(text) {
  document.title = text ? `${text} · Data Quality Sentinel` : 'Data Quality Sentinel';
}

// ===========================================================================
// Formatting. Every formatter returns '—' for missing or invalid input.
// ===========================================================================

// Dates show in the user's own time zone with British day-month order.
const dateTimeFormat = new Intl.DateTimeFormat('en-GB', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
});
const dateOnlyFormat = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });

/** '2026-12-08T10:00:00Z' -> '8 Dec 2026, 10:00' (in the user's time zone). */
export function formatDate(value, { time = true } = {}) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return (time ? dateTimeFormat : dateOnlyFormat).format(date);
}

/** A <time> element, so the exact timestamp is machine-readable. */
export function timeEl(value, options) {
  const text = formatDate(value, options);
  return text === '—' ? el('span', { class: 'muted' }, text) : el('time', { datetime: value }, text);
}

const numberFormats = new Map();
/** 1234.5 -> '1,234.5'. options.decimals fixes the number of decimal places. */
export function formatNumber(value, { decimals } = {}) {
  if (typeof value !== 'number' || !Number.isFinite(value)) return '—';
  const key = decimals ?? 'auto';
  if (!numberFormats.has(key)) {
    numberFormats.set(
      key,
      new Intl.NumberFormat(
        'en-GB',
        decimals === undefined
          ? { maximumFractionDigits: 2 }
          : { minimumFractionDigits: decimals, maximumFractionDigits: decimals }
      )
    );
  }
  return numberFormats.get(key).format(value);
}

/** Quality score as sent by the server, to one decimal place. Never calculated here. */
export function formatScore(score) {
  return formatNumber(score, { decimals: 1 });
}

/**
 * part / whole as a percentage, e.g. the share of rows that failed a rule.
 * This is display arithmetic only; it is not the quality score.
 */
export function formatPercent(part, whole, { decimals = 1 } = {}) {
  if (typeof part !== 'number' || typeof whole !== 'number' || whole <= 0) return '—';
  return `${formatNumber((part / whole) * 100, { decimals })}%`;
}

/** 5242880 -> '5.0 MB' */
export function formatBytes(bytes) {
  if (typeof bytes !== 'number' || !Number.isFinite(bytes) || bytes < 0) return '—';
  if (bytes < 1024) return `${bytes} bytes`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

// ===========================================================================
// URLs
// ===========================================================================

/**
 * Reads a positive whole-number ID from the page's query string, e.g.
 * getIdFromQuery('datasetId') on 'report.html?datasetId=3' returns 3.
 * Returns null if it is missing or not a positive whole number, so the page
 * can show "not found" instead of sending junk to the server.
 */
export function getIdFromQuery(name) {
  return toPositiveId(new URLSearchParams(location.search).get(name));
}

/** pageUrl('report.html', { datasetId: 3, runId: 12 }) -> 'report.html?datasetId=3&runId=12' */
export function pageUrl(page, params = {}) {
  const query = Object.entries(params)
    .filter(([, value]) => value !== undefined && value !== null)
    .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(String(value))}`)
    .join('&');
  return query ? `${page}?${query}` : page;
}
