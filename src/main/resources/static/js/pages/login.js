/**
 * js/pages/login.js
 * ---------------------------------------------------------------------------
 * Public login page. The session is created and managed by the server; this
 * page never stores a password, token or user detail in browser storage.
 */
import { login, safeNextPage } from '../api.js';
import {
  el,
  showError,
  showMessage,
  setBusy,
  setTitle,
} from '../dom.js';
import { initLayout } from '../layout.js';

await initLayout({ requireAuth: false });
setTitle('Log in');

const params = new URLSearchParams(location.search);
const main = document.getElementById('main');
const messageArea = el('div', { 'aria-live': 'polite' });

const email = el('input', {
  id: 'email',
  name: 'email',
  type: 'email',
  autocomplete: 'email',
  required: true,
  maxlength: '254',
  autocapitalize: 'none',
  spellcheck: 'false',
});

const password = el('input', {
  id: 'password',
  name: 'password',
  type: 'password',
  autocomplete: 'current-password',
  maxlength: '72',
  required: true,
});

const submit = el('button', { type: 'submit', class: 'btn' }, 'Log in');

const form = el(
  'form',
  { class: 'form', novalidate: true },
  makeField('Email address', email, 'Enter the email address you registered with.'),
  makeField('Password', password),
  el('div', { class: 'form-actions' }, submit)
);

form.addEventListener('submit', handleSubmit);

const panel = el(
  'section',
  { class: 'auth-panel', 'aria-labelledby': 'page-title' },
  el('h1', { id: 'page-title' }, 'Log in'),
  el('p', { class: 'subtitle' }, 'Sign in to view your private datasets and reports.'),
  messageArea,
  form,
  el(
    'p',
    { class: 'form-note' },
    'New to Data Quality Sentinel? ',
    el('a', { href: 'register.html' }, 'Create an account')
  )
);

main.replaceChildren(panel);

if (params.get('loggedOut') === '1') {
  showMessage(messageArea, 'You have been logged out.', 'success');
}

if (params.has('error')) {
  showMessage(messageArea, 'Invalid email address or password. Please try again.', 'error');
}

if (params.has('locked')) {
  showMessage(messageArea, 'Your account is temporarily locked after too many failed attempts. Please try again in five minutes.', 'error');
}

if (params.get('registered') === '1') {
  showMessage(messageArea, 'Your account has been created. Log in to continue.', 'success');
}

async function handleSubmit(event) {
  event.preventDefault();
  messageArea.replaceChildren();

  if (!form.reportValidity()) return;

  setBusy(submit, true, 'Logging in…');

  try {
    // Keep the password only in this function call. It is not written to
    // localStorage, sessionStorage, the URL or the console.
    const result = await login(email.value.trim(), password.value);

    if (result && result.redirectUrl) {
      location.assign(result.redirectUrl);
      return;
    }

    const requestedNext = safeNextPage(params.get('next'));
    location.assign(requestedNext || 'index.html');
  } catch (error) {
    setBusy(submit, false);
    password.value = '';
    showError(messageArea, error);
    password.focus();
  }
}

function makeField(labelText, control, hintText = '') {
  const children = [
    el('label', { for: control.id }, labelText),
  ];

  if (hintText) {
    children.push(el('span', { class: 'hint', id: `${control.id}-hint` }, hintText));
    control.setAttribute('aria-describedby', `${control.id}-hint`);
  }

  children.push(control);
  return el('div', { class: 'field' }, children);
}
