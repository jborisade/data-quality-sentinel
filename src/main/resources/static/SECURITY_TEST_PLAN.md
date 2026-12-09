# Person 1 — Authentication and security completion

This checklist tests the real Spring Boot/MySQL backend. Mock mode and a
successful page render do not prove authentication security.

## 1. Registration

1. Start the application with `USE_MOCK = false` and open
   `http://localhost:8080/register.html`.
2. Create an account using a test email and a password of at least 8 characters.
3. Confirm the browser redirects to `login.html?registered=1`.
4. Try the same email again; it must not create a second user.
5. Try an invalid email, a password shorter than 8 characters, and a password
   longer than BCrypt's 72 UTF-8 byte limit; each must be rejected.
6. In MySQL, run `SELECT email, password_hash FROM users;`. Confirm the stored
   value is a BCrypt hash (commonly begins with `$2a$` or `$2b$`) and is not the
   original password.

## 2. Login and failed attempts

1. Log in with the test email and correct password. The browser should reach
   `/index.html` and the header should show the signed-in email.
2. Log out, then try an incorrect password. The page should return to
   `login.html?error` with a generic message; it must not say whether the email
   exists.
3. Submit five incorrect attempts for a test email. The application should
   show the temporary-lock message and refuse further authentication for five
   minutes. Do not test this using a real personal account.
4. While the lock is active, repeated attempts must not extend its expiry.
5. Restarting the application clears this demo's in-memory lockout counter.
   This lockout is deliberately bounded and is not a substitute for a shared
   rate limiter in a multi-instance production deployment.

## 3. Session and logout

1. Open DevTools → Application/Storage → Cookies for `localhost`.
2. Confirm `JSESSIONID` is HttpOnly and SameSite=Lax.
3. Confirm the session ID changes after successful login (session-fixation
   protection).
4. Confirm the app does not store passwords, session IDs or authentication
   tokens in localStorage or sessionStorage.
5. Click Log out. The browser should return to the login page.
6. Open `http://localhost:8080/api/me` after logout. It must return HTTP 401.

## 4. CSRF

1. Open the login or registration page and inspect cookies. The app should
   obtain an `XSRF-TOKEN` cookie from `GET /csrf`.
2. The frontend must send the token in the `X-XSRF-TOKEN` header for POST,
   PUT, PATCH and DELETE requests.
3. In DevTools, test a state-changing request without the header. The server
   should reject it with HTTP 403.
4. Repeat with the current token header. A valid request should pass CSRF
   validation (it can still fail later if its body or ownership is invalid).
5. Confirm `XSRF-TOKEN` is readable by same-origin JavaScript; this is required
   by the double-submit-cookie approach. `JSESSIONID` must remain HttpOnly.

## 5. Authenticated identity and ownership

- The server derives the user's ID from the authenticated session through
  `CurrentUserHelper`; clients must never submit a trusted `userId`.
- Every dataset/rule/run/report query must include the current owner's ID,
  e.g. `WHERE dataset_id = ? AND user_id = ?`, or join through a dataset that
  is checked against `user_id`.
- Create two test accounts. Upload a dataset as account A, then try to access
  its profile, rules, runs, rejected rows and reports as account B.
- Account B must not read, modify or delete account A's data. Return the same
  user-facing not-found response for nonexistent and non-owned IDs.

## 6. HTTPS deployment setting

For local `http://localhost` development, leave `APP_COOKIE_SECURE` unset.
When the site is deployed over HTTPS, set `APP_COOKIE_SECURE=true`. Do not use
plain HTTP for real user accounts or production data.

## Current implementation boundary

P1 supplies account registration/login, BCrypt password hashing, the server
session, CSRF protection, logout, `/api/me`, and the shared current-user-ID
helper. The uploaded project does not yet contain the missing P3/P4/P5
controllers (profiling, rules, validation runs and rejected rows), so their
record-level ownership checks cannot be completed until those endpoints exist.
