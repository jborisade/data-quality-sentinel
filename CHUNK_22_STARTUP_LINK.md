# Chunk 22 — Startup link in Terminal

## Purpose

When the app is started with `./mvnw spring-boot:run`, Spring Boot prints a
lot of log lines and no link to open. Team members (and the demo) had to
remember the address. The app now prints one clear line when it is ready:

```text
App running at: http://localhost:8080
```

Most terminals (macOS Terminal, VS Code, Windows Terminal) make this a
clickable link (Cmd+click or Ctrl+click), so the app opens straight away.

## How it works

`config/StartupLink.java` is a Spring `@Component` with one method marked
`@EventListener(ApplicationReadyEvent.class)`. Spring calls it once, after
the web server has started and every startup step (including
`RuleSoftDeleteSchemaMigration` and `ValidationResultSchemaMigration`) has
finished. So the link only appears when the app can really take requests.

The port is read from `local.server.port`, which is the port the server
actually opened. If someone changes `server.port`, the link still shows the
right number. If the property is missing, it falls back to `8080`.

## Files

| File | Change |
|---|---|
| `config/StartupLink.java` | New. Prints the link when the app is ready |
| `CONTRACT.md` | New "Startup link (Chunk 22)" section |

No API route, database table, `pom.xml` dependency or frontend file changed.

## Security notes

- The line holds only the host and port. It prints no password, session ID,
  database setting or CSV data.
- It always says `localhost`, so it never shows the machine's network address
  in shared logs or screenshots.
- It does not change which addresses the server listens on; that is still
  Spring Boot's default.

## Verification

- Start the app with `./mvnw spring-boot:run`. After the
  `Started DataQualitySentinelApplication` line, Terminal shows
  `App running at: http://localhost:8080`. Cmd+click (Mac) or Ctrl+click
  (Windows) opens the app in the browser.
- Start with `./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8081`:
  the line shows `http://localhost:8081`.
- If startup fails (for example a wrong `DB_PASSWORD`), the line is not
  printed, because the app never becomes ready.

## Limitations

- The link always uses `localhost`. On a deployed server the real address is
  different; the line is meant for local development and the demo.
- It is printed with `System.out`, not the logger, so it has no timestamp
  and is not affected by log level settings.
