/**
 * js/chart.js
 * ---------------------------------------------------------------------------
 * Small SVG charts for the dashboard and run history. No chart library or
 * external resource is used. SVG labels and a hidden HTML table provide an
 * accessible text alternative to the plotted line.
 *
 * Scores come from the API. This file positions the supplied values on a
 * 0-to-100 display scale; it never calculates a quality score.
 */
import { el, svgEl, buildTable, formatDate, formatScore } from './dom.js';
import { SCORE_WARN_BELOW } from './config.js';
const CHART_WIDTH = 720;
const CHART_HEIGHT = 280;
const MARGIN = { top: 22, right: 20, bottom: 48, left: 48 };

/**
 * Creates an accessible score history chart.
 *
 * @param {object} options
 * @param {Array<{startedAt: string, score: number, runId?: number}>} options.points
 * @param {string} options.title Visible heading used by assistive technology
 * @param {string} options.description Short explanation of the chart
 * @param {number|null} options.threshold Optional warning line, normally 80
 * @returns {HTMLElement} A chart wrapper containing an SVG and data table
 */
export function createLineChart({
  points = [],
  title = 'Score history',
  description = 'Quality score by run date. Scores range from 0 to 100.',
  threshold = null,
} = {}) {
  const usablePoints = cleanPoints(points);
  const wrapper = el('div', { class: 'chart' });

  if (usablePoints.length === 0) {
    wrapper.append(el('p', { class: 'empty-state' }, 'There are no runs to chart yet.'));
    return wrapper;
  }

  const titleId = 'score-chart-title';
  const descriptionId = 'score-chart-description';
  const plot = plotArea();
  const svg = svgEl(
    'svg',
    {
      viewBox: `0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`,
      role: 'img',
      'aria-labelledby': `${titleId} ${descriptionId}`,
      focusable: 'false',
    },
    svgEl('title', { id: titleId }, title),
    svgEl('desc', { id: descriptionId }, description),
    ...buildGrid(plot),
    thresholdLine(plot, threshold),
    scoreLine(usablePoints, plot),
    ...scorePoints(usablePoints, plot),
    ...dateLabels(usablePoints, plot)
  );

  wrapper.append(svg);

  // The chart can be understood without seeing the SVG. Keep the table
  // available to screen readers while avoiding a second visual presentation.
  const dataTable = buildTable({
    caption: `${title} data`,
    hideCaption: true,
    columns: [
      { label: 'Run date', value: (point) => formatDate(point.startedAt) },
      { label: 'Quality score', value: (point) => `${formatScore(point.score)}%`, numeric: true },
      { label: 'Run ID', value: (point) => point.runId ?? '—', numeric: true },
    ],
    rows: usablePoints,
    emptyMessage: 'There are no runs to chart yet.',
  });
  dataTable.classList.add('visually-hidden');
  wrapper.append(dataTable);

  return wrapper;
}

/**
 * Creates the small trend line used in the dashboard dataset table.
 * It is labelled as an image, because its exact values are already available
 * in the separate History page.
 */
export function createSparkline(points = [], label = 'Score trend') {
  const usablePoints = cleanPoints(points);
  if (usablePoints.length === 0) return el('span', { class: 'muted' }, '—');

  const width = 100;
  const height = 24;
  const coordinates = usablePoints.map((point, index) => {
    const x = usablePoints.length === 1 ? width / 2 : 2 + (index / (usablePoints.length - 1)) * (width - 4);
    const y = 2 + ((100 - point.score) / 100) * (height - 4);
    return `${x.toFixed(1)},${y.toFixed(1)}`;
  });

  const svg = svgEl(
    'svg',
    {
      class: 'sparkline',
      viewBox: `0 0 ${width} ${height}`,
      role: 'img',
      'aria-label': label,
      focusable: 'false',
    },
    svgEl('polyline', { class: 'chart-line', points: coordinates.join(' ') })
  );

  return svg;
}

function cleanPoints(points) {
  if (!Array.isArray(points)) return [];
  return points
    .filter(
      (point) =>
        point &&
        typeof point.score === 'number' &&
        Number.isFinite(point.score) &&
        point.score >= 0 &&
        point.score <= 100 &&
        typeof point.startedAt === 'string'
    )
    .slice()
    .sort((a, b) => Date.parse(a.startedAt) - Date.parse(b.startedAt));
}

function plotArea() {
  return {
    left: MARGIN.left,
    right: CHART_WIDTH - MARGIN.right,
    top: MARGIN.top,
    bottom: CHART_HEIGHT - MARGIN.bottom,
    width: CHART_WIDTH - MARGIN.left - MARGIN.right,
    height: CHART_HEIGHT - MARGIN.top - MARGIN.bottom,
  };
}

function xFor(index, count, plot) {
  return count === 1 ? plot.left + plot.width / 2 : plot.left + (index / (count - 1)) * plot.width;
}

function yFor(score, plot) {
  return plot.top + ((100 - score) / 100) * plot.height;
}

function buildGrid(plot) {
  const elements = [];
  for (const score of [0, 25, 50, 75, 100]) {
    const y = yFor(score, plot);
    elements.push(
      svgEl('line', { class: 'chart-grid', x1: plot.left, y1: y, x2: plot.right, y2: y }),
      svgEl('text', { class: 'chart-axis-label', x: plot.left - 10, y: y + 4, 'text-anchor': 'end' }, String(score))
    );
  }
  return elements;
}

function thresholdLine(plot, threshold) {
  if (typeof threshold !== 'number' || !Number.isFinite(threshold) || threshold < 0 || threshold > 100) {
    return null;
  }
  const y = yFor(threshold, plot);
  return svgEl('line', { class: 'chart-threshold', x1: plot.left, y1: y, x2: plot.right, y2: y });
}

function scoreLine(points, plot) {
  const coordinates = points.map((point, index) => `${xFor(index, points.length, plot)},${yFor(point.score, plot)}`);
  if (coordinates.length === 1) return null;
  return svgEl('polyline', { class: 'chart-line', points: coordinates.join(' ') });
}

function scorePoints(points, plot) {
  return points.map((point, index) => {
    const date = formatDate(point.startedAt);
    const score = formatScore(point.score);
    const label = `${date}: ${score}%`;
    return svgEl(
      'circle',
      {
        class: point.score < SCORE_WARN_BELOW ? 'chart-point is-low' : 'chart-point',
        cx: xFor(index, points.length, plot),
        cy: yFor(point.score, plot),
        r: 4,
        'aria-label': label,
      },
      svgEl('title', {}, label)
    );
  });
}

function dateLabels(points, plot) {
  const indexes = points.length <= 3
    ? points.map((_, index) => index)
    : [...new Set([0, Math.floor((points.length - 1) / 2), points.length - 1])];

  return indexes.map((index) => {
    const point = points[index];
    return svgEl(
      'text',
      {
        class: 'chart-axis-label',
        x: xFor(index, points.length, plot),
        y: plot.bottom + 28,
        'text-anchor': index === 0 ? 'start' : index === points.length - 1 ? 'end' : 'middle',
      },
      formatDate(point.startedAt, { time: false })
    );
  });
}
