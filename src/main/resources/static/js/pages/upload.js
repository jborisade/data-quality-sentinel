/**
 * js/pages/upload.js
 * ---------------------------------------------------------------------------
 * Uploads one CSV using the API helper. Browser checks give quick feedback;
 * P2 MUST repeat the extension, content and size checks on the server.
 */
import { uploadDataset, validateUploadFile } from '../api.js';
import {
  el,
  showError,
  setBusy,
  formatBytes,
  pageUrl,
  setTitle,
} from '../dom.js';
import { initLayout } from '../layout.js';

await initLayout();
setTitle('Upload CSV');

const main = document.getElementById('main');
const messageArea = el('div', { 'aria-live': 'polite' });
const fileInput = el('input', {
  id: 'csv-file',
  name: 'file',
  type: 'file',
  accept: '.csv,text/csv',
  required: true,
});
const fileDetails = el('p', { class: 'hint', id: 'file-details' }, 'No file selected.');
const submit = el('button', { type: 'submit', class: 'btn' }, 'Upload CSV');

const form = el(
  'form',
  { class: 'form' },
  el(
    'div',
    { class: 'field' },
    el('label', { for: 'csv-file' }, 'Choose a CSV file'),
    el('span', { class: 'hint', id: 'upload-hint' }, 'Maximum file size: 5 MB. The first row must contain column names.'),
    fileInput,
    fileDetails
  ),
  el(
    'div',
    { class: 'form-actions' },
    submit
  )
);

form.addEventListener('submit', handleSubmit);
fileInput.addEventListener('change', updateFileDetails);

const content = el(
  'section',
  { 'aria-labelledby': 'page-title' },
  el(
    'div',
    { class: 'page-header' },
    el(
      'div',
      {},
      el('h1', { id: 'page-title' }, 'Upload a CSV'),
      el('p', { class: 'subtitle' }, 'Add a dataset before profiling its columns and defining quality rules.')
    )
  ),
  messageArea,
  form,
  el(
    'p',
    { class: 'form-note' },
    'Only CSV files are accepted. The server must check the file type and size again; browser checks can be bypassed.'
  )
);

main.replaceChildren(content);

function updateFileDetails() {
  const file = fileInput.files?.[0] ?? null;

  if (!file) {
    fileDetails.textContent = 'No file selected.';
    fileInput.removeAttribute('aria-invalid');
    return;
  }

  fileDetails.textContent = `${file.name} · ${formatBytes(file.size)}`;

  const problem = validateUploadFile(file);
  if (problem) {
    fileInput.setAttribute('aria-invalid', 'true');
  } else {
    fileInput.removeAttribute('aria-invalid');
  }
}

async function handleSubmit(event) {
  event.preventDefault();
  messageArea.replaceChildren();

  const file = fileInput.files?.[0] ?? null;
  const problem = validateUploadFile(file);

  if (problem) {
    showError(messageArea, problem);
    fileInput.focus();
    return;
  }

  setBusy(submit, true, 'Uploading…');
  fileInput.disabled = true;

  try {
    const dataset = await uploadDataset(file);

    const datasetId = dataset?.id;
    const success = el(
      'div',
      { class: 'alert alert-success', role: 'status' },
      el('p', {}, `${file.name} was uploaded successfully.`),
      Number.isSafeInteger(datasetId) && datasetId > 0
        ? el('a', { href: pageUrl('profile.html', { datasetId }) }, 'View dataset profile')
        : el('a', { href: 'index.html' }, 'View your datasets')
    );

    messageArea.replaceChildren(success);
    form.reset();
    fileDetails.textContent = 'No file selected.';
    fileInput.removeAttribute('aria-invalid');
  } catch (error) {
    showError(messageArea, error);
  } finally {
    setBusy(submit, false);
    fileInput.disabled = false;
  }
}
