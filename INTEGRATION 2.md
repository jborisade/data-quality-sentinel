# Data Quality Sentinel — integration guide

This guide connects the plain JavaScript frontend to the Spring Boot backend.
The current frontend package is already laid out as Spring Boot static content.

## 1. Copy the frontend

Copy the contents of this package's root (the HTML files, `css/`, and `js/`)
into the backend project at:

```text
src/main/resources/static/
```

Do not copy the `backend-stubs/` folder into the static folder. The stub Java
source belongs under the backend project's Java source tree (see section 5).

## 2. Test without the backend

Open the project folder in VS Code and use Live Server on `login.html`, or run
`py -m http.server 8000` from the folder containing the HTML files. Keep
`USE_MOCK = true` in `js/config.js`. Mock mode is intended for UI development;
mock changes are in-memory and are not persistent across full page reloads.

## 3. Switch to the real API

In `src/main/resources/static/js/config.js`, change:

```js
export const USE_MOCK = true;
```

to:

```js
export const USE_MOCK = false;
```

For the normal Spring Boot deployment, leave `API_BASE = ''`. The frontend and
`/api/...` endpoints then share the same origin, avoiding cross-origin cookie
and CORS complications. Do not set `API_BASE` to the Live Server origin.

The frontend calls only the routes in `CONTRACT.md`. Before switching the team
demo to real mode, each owner should complete their endpoint checklist below.

## 4. Endpoint owners and hand-off

| Person | Owns | Must confirm |
|---|---|---|
| P1 | Auth and security | Session cookie, CSRF cookie/header, 401 handling, registration/login/logout/me |
| P2 | CSV upload and dataset list | Multipart field `file`, 5 MB server limit, dataset response and ownership |
| P3 | Profile | Exact column-statistics response and null handling |
| P4 | Rules | Five rule types, parameter validation, ownership and delete response |
| P5 | Rule execution/rejected rows | Five rule types, run semantics, failed-row definition, rejected-row pagination |
| P6 | Frontend/report integration | Run-history endpoint, full-run response, report and history rendering |

P5/P6 should agree who implements each run route; the suggested division is in
`CONTRACT.md`. One route must have one controller owner.

## 5. Optional Java stub controller

The sample controller is at:

```text
backend-stubs/src/main/java/com/example/sentinel/stubs/StubController.java
```

Copy it into the backend project at:

```text
src/main/java/com/example/sentinel/stubs/StubController.java
```

It uses Spring Web and Spring Context annotations already present in a typical
Spring Boot web application; it adds no dependency. It is annotated with
`@Profile("stubs")`, so it is registered only when the `stubs` profile is
active. Start the application with that profile only if the backend team wants
the hardcoded responses:

```powershell
# Maven wrapper on Windows
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=stubs
```

or:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=stubs
```

The stub is for route/shape integration, not production authentication. It
does not implement real user registration, password hashing, session
establishment, CSRF configuration, persistence, CSV parsing, ownership checks,
or a rules engine. Existing Spring Security filters may still reject requests
before they reach the stub controller; P1 must configure a safe development
profile or test through the actual security setup. Do not deploy the stub
profile publicly. Remove/disable it when real controllers are ready to avoid
ambiguous route mappings.

## 6. CSRF and authentication integration (P1)

The frontend requests `/csrf` when the `XSRF-TOKEN` cookie is not present.
Spring Security uses `CookieCsrfTokenRepository` with a JavaScript-readable
CSRF cookie; the session cookie remains HttpOnly. The frontend sends the cookie
value in `X-XSRF-TOKEN` for POST/DELETE requests.

Login is Spring Security form login: `POST /login` with URL-encoded `email`
and `password` fields. Registration is `POST /register` with the same field
names. Logout is `POST /logout`. `GET /api/me` returns `{email}` for the
current authenticated user. These authentication requests use form encoding,
not the JSON payloads in the original draft contract.

For API paths, unauthenticated requests should produce HTTP 401 rather than a
302 redirect to a server-rendered login page. The frontend handles 401 itself.
Login/register requests do not auto-redirect on 401 because that status can
mean invalid credentials.

If using Live Server at `127.0.0.1:5500` while the API runs at `localhost:8080`,
that is cross-origin. Prefer serving the frontend through Spring Boot. If
cross-origin testing is unavoidable, P1 must configure explicit CORS origins,
credentials, cookie SameSite/Secure behaviour, and CSRF; do not use wildcard
CORS with credentials.

## 7. Endpoint acceptance checklist

### P1 — Authentication
- [ ] `POST /register` accepts URL-encoded `email` and `password` fields.
- [ ] Passwords are hashed server-side; never stored/logged in plaintext.
- [ ] `POST /login` accepts URL-encoded `email` and `password` and establishes an HttpOnly session cookie.
- [ ] Bad credentials redirect to `/login.html?error`; locked accounts redirect to `/login.html?locked`.
- [ ] `POST /logout` invalidates the session.
- [ ] `GET /api/me` returns `{email}` when signed in and 401 otherwise.
- [ ] `GET /csrf` issues the `XSRF-TOKEN` cookie; POST/DELETE requests send `X-XSRF-TOKEN`.
- [ ] API authentication failures are status responses, not HTML redirects.

### P2 — Dataset upload/list
- [ ] `POST /api/datasets` reads multipart field `file`.
- [ ] Server enforces extension/content validation and 5 MB request/file limits.
- [ ] Response includes positive numeric `id`, `name`, `rowCount`, `createdAt`, `latestScore`.
- [ ] `GET /api/datasets` returns only the current user's datasets.
- [ ] Oversized, malformed, empty and non-CSV uploads receive useful safe errors.

### P3 — Profile
- [ ] `GET /api/datasets/{id}/profile` returns `datasetId`, `name`, `rowCount`, `columns`.
- [ ] Each column has `name`, `type`, `nullCount`, `distinctCount`, `min`, `max`.
- [ ] Empty/undefined min and max are represented consistently (prefer JSON null).
- [ ] Another user's dataset cannot be profiled by changing the ID.

### P4 — Rules
- [ ] GET returns an array of rules with `id`, `type`, `column`, `params`.
- [ ] POST accepts `{type,column,params}` and returns the created rule.
- [ ] NOT_NULL, UNIQUE, RANGE, FORMAT/EMAIL and FOREIGN_KEY are validated.
- [ ] Range bounds are numeric and min is not greater than max.
- [ ] Foreign-key target dataset ownership and target column are checked server-side.
- [ ] DELETE checks rule ownership and returns 2xx (204 is acceptable).

### P5 — Execution/rejected rows
- [x] POST run executes only active rules belonging to the user's dataset.
  Implemented rule types: NOT_NULL, UNIQUE, RANGE, FORMAT/EMAIL and FOREIGN_KEY.
- [ ] FOREIGN_KEY rechecks the referenced dataset's ownership at run time,
  verifies one exact unambiguous reference column, and compares non-missing
  values exactly and case-sensitively.
- [ ] Response contains the complete run shape in `CONTRACT.md`.
- [ ] Score is calculated by the agreed backend formula and is between 0 and 100.
- [x] `failedRows` counts distinct source rows; rejected-entry `total` counts failed row/rule pairs.
- [x] Rejected endpoint uses 1-based `page`, `pageSize`, `total`, and `rows`.
- [x] Each rejected entry includes `rowNumber`, `ruleId`, `column`, `value`, and `reason`.
- [x] Rejected-entry reads are limited to completed runs owned by the signed-in user; page size is capped at 100.

### P6 — Report/history integration
- [x] GET dataset runs returns an owner-scoped array of completed
  `{runId,startedAt,score}` summaries, newest first; an owned dataset without
  completed runs returns `[]`.
- [x] GET run returns the full run shape, including numeric `datasetId`.
- [x] Run IDs and dataset IDs are numeric JSON values.
- [x] A run from another user's dataset is not retrievable.
- [x] Scores are returned by the server; frontend does not calculate them.
- [x] Empty history, empty rule results, and empty rejected rows are valid responses.

## 8. Final team smoke test

1. Start the backend and open `/login.html` on the Spring Boot origin.
2. Register a test account, log in, and confirm `/api/me` shows that account.
3. Upload a synthetic CSV containing a blank field, duplicate value, invalid email,
   out-of-range number and orphaned foreign key.
4. Check the profile values against the source CSV.
5. Create each rule type and run the checks.
6. Open the report, inspect rejected rows, change pages, then open history.
7. Log out; confirm protected pages redirect to login.
8. Sign in as a second test user and confirm the first user's dataset IDs do not
   reveal or return the first user's data.


## 9. Final integration note (Chunk 17)

The Report page supports both a specific report URL with `datasetId` and
`runId`, and a dataset-only URL with `datasetId`. The latter loads the most
recent completed run from the owner-scoped history endpoint. After a report is
loaded or a new run completes, the page stores the selected run ID in the URL
so refresh opens that same saved report. See `CHUNK_17_FINAL_INTEGRATION.md`
and the Chunk 17 section in `MANUAL_TEST.md`.

The `[x]` items above describe implemented source-level behaviour, not proof
that the complete application has passed a live MySQL/browser test. Run the
manual/security checklists and a full Maven build in the team's environment.
