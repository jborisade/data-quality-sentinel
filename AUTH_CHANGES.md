# Person 1 — authentication/security changes

This update completes the authentication foundation that is present in the
current project archive.

## Main changes

- Explicitly configured Spring Security to process login submissions at
  `POST /login`; the custom static form remains at `GET /login.html`.
- Kept registration at `POST /register` and logout at `POST /logout`.
- Retained CSRF protection for all state-changing requests and made the
  `XSRF-TOKEN` cookie available to same-origin JavaScript for the existing
  `X-XSRF-TOKEN` header flow.
- Set `JSESSIONID` to HttpOnly and both cookies to SameSite=Lax. The Secure
  flag is controlled by `APP_COOKIE_SECURE` so local HTTP development works
  while HTTPS deployment can enable it.
- Explicitly use server-side sessions and rotate the session ID on login.
- Use BCrypt strength 12 for newly created password hashes. Registration
  validates the email, requires at least 8 password characters and rejects
  passwords exceeding BCrypt's 72 UTF-8 byte limit.
- Kept generic invalid-credential feedback and fixed the lockout handler so
  retries during an active lock do not keep extending it.
- Bound the in-memory failed-login tracker to reduce unbounded growth.
- Made `/api/me` a no-store endpoint and kept unauthenticated API requests at
  HTTP 401.
- Clarified `CurrentUserHelper`: downstream controllers must derive the owner
  ID from the authenticated session, never from a client-supplied ID.

## Files changed

- `config/SecurityConfig.java`
- `service/AuthService.java`
- `controller/AuthController.java`
- `security/CurrentUserHelper.java`
- `resources/application.properties`
- `resources/static/js/api.js`
- `resources/static/js/pages/login.js`
- `resources/static/js/pages/register.js`
- `README.md`, `CONTRACT.md`, `INTEGRATION_STATUS.md`
- `SECURITY_TEST_PLAN.md`

## Important limitations

The five-attempt lockout is in-memory and intended only as a small single-server
project safeguard. It resets when the app restarts and is not a shared rate
limiter for a production cluster. Also, this archive does not contain the P3,
P4 or P5 API modules, so their record-level ownership queries must be written
when those endpoints are added. `SECURITY_TEST_PLAN.md` explains how to verify
those checks with two separate accounts.

The code and frontend syntax were reviewed in this environment. A Maven compile
could not be completed here because the Maven distribution could not be
_downloaded_ in the build environment; run the Maven build on the project
computer before merging it into the group's main branch.
