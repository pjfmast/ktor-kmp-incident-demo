# Ktor & KMP Incident Demo

[![Kotlin]][kotlin-url]
[![Ktor]][ktor-url]
[![Compose]][compose-url]
[![Kotlin Toolchain]][toolchain-url]

This project is a modern full-stack demo application (`ktor-kmp-incident-demo`) structured as a multi-module Kotlin project (Amper / Kotlin Toolchain) combining a Ktor backend server and a Compose Multiplatform client for Android, desktop and web, plus an iOS skeleton.

### Project Modules

The layout follows the KMP-KTC template: all client platforms live under `app/`, the contracts shared with the server live in `core`. Module names in commands are the folder names (`-m shared`, `-m androidApp`, ...).

- **`app/shared`**: Compose Multiplatform library (`kmp/lib`, `[android, jvm, wasmJs, iosArm64, iosSimulatorArm64]`) with the complete client app: screens, ViewModels, Navigation3, Koin, Ktor client and repositories, using the `core` DTOs. Package: `incident.client.*`
  - The Koin Compiler Plugin validates the dependency graph at compile time; the project uses its Kotlin 2.5-compatible `1.3.0-Beta1` release until stable `1.3.0` is available.
  - `src/` – code for every platform; translated texts in `composeResources/values*/strings.xml`.
  - `src@android/` – camera/photo picker with runtime permissions and DataStore; MapLibre supplies location.
  - `src@nonAndroid/` – shared by desktop, web and iOS: key-value storage; MapLibre supplies platform location where available.
  - `src/incidents/ui/components/IncidentMap.kt` – shared MapLibre Compose map used by every platform.
  - `src@jvm/` (desktop: file dialog, `java.util.prefs`), `src@wasmJs/` (web: file input, `localStorage`) and `src@ios/` (iOS: `NSUserDefaults`, Darwin HTTP engine, no photos yet).
- **`app/androidApp`**: Android app (`android/app`), a thin shell around `app/shared`. Talks to the hosted server on Nodge (`https://incident-app.hosting.nodge.ai`). Package: `incident.android`
- **`app/desktopApp`**: Desktop app (`jvm/app`, Windows/macOS/Linux) around `app/shared`. Talks to the hosted server on Nodge, or to `INCIDENT_SERVER_URL`. Package: `incident.desktop`
- **`app/webApp`**: Web app (`wasm-js/app`, Kotlin/Wasm in the browser) around `app/shared`. On the development web server it talks to the local server on port 8080; `?server=…` picks another one. Package: `incident.web`
- **`app/iosApp`**: iOS app skeleton (`ios/app`, from the KMP-KTC template) around `app/shared`, with the Xcode project in `module.xcodeproj`. Talks to the hosted server on Nodge. Package: `incident.ios`. **iOS can only be built on macOS** (Xcode); on Windows and Linux the iOS targets are configured but not compiled.
- **`core`**: Kotlin Multiplatform library (`kmp/lib`, `[jvm, android, iosArm64, iosSimulatorArm64, wasmJs]`) containing shared domain models, Enums (`Priority`, `Status`, `Category`, `Role`), DTOs, and serialization contracts. Package: `incident.core.*`
- **`server`**: Ktor backend service depending on `core`. Implements JWT authentication, role-based authorization, Exposed ORM persistence, and REST endpoints. Package: `incident.server.*`
- **`dashboard`**: Console tool that follows the live incident stream (SSE) of the server, depending on `core`. Package: `incident.dashboard`

#### Platform differences

| | Android | Desktop | Web | iOS (skeleton) |
|:---|:---|:---|:---|:---|
| Map/location | MapLibre + Android location | MapLibre + desktop location when available | MapLibre + browser location | MapLibre + Core Location |
| Photos | camera + photo picker | file dialog | file input (kept in memory) | not yet |
| Token storage | DataStore | Java preferences | `localStorage` | `NSUserDefaults` |
| Language | system language + settings shortcut | OS language | browser language | system language |

MapLibre Compose uses each platform's location service when available. Android uses Google Play services fused location through MapLibre's optional runtime, with a fallback to Android's built-in location provider on devices without Google Play services. Browser location requires HTTPS or `localhost`; desktop location depends on the operating system and its matching MapLibre runtime.

MapLibre Compose desktop requires Java 25 or later and the `--enable-native-access=ALL-UNNAMED` JVM argument; the project includes the Windows x64 OpenGL and location runtimes. OpenGL is used instead of Vulkan because the Windows Vulkan renderer of MapLibre Compose 0.21.0 scrambles the map on Intel GPUs ([maplibre-compose#2098](https://github.com/maplibre/maplibre-compose/pull/2098), fixed after 0.21.0); switch back to `maplibre-compose-runtime-vulkan-windows-x64` once a release includes that fix. When packaging for another desktop OS or CPU, select that platform's matching runtimes. The iOS target requires iOS 15.5 or later; its required MapLibre linker flags are configured in the Xcode project, and building it requires macOS and Xcode.

---

### Highlights & Modern Tech Stack

- **Build System**: Built with the modern **Kotlin Toolchain** (powered by Amper) in a multi-module layout (`app/androidApp`, `app/desktopApp`, `app/iosApp`, `app/webApp`, `app/shared`, `core`, `server`, `dashboard`).
- **Architecture**: `embeddedServer(Netty)` pattern with explicit, type-safe `Dependencies` passing and isolated test doubles.
- **Ktor 3.6**: Modern typed authentication API (`jwt<User>`) with direct `User` principals and declarative roles (`withRoles`, `authenticateWith`).
- **Security & Authorization**: Hierarchical Role-Based Access Control (RBAC), fine-grained Resource Ownership checks (ABAC), and endpoint rate limiting (`RateLimit`).
- **HTTP Standards & Observability**: Structured request logging (`CallLogging`), standard `HEAD` support (`AutoHeadResponse`), and typed exception mapping (`StatusPages`).
- **Persistence**: **JetBrains Exposed** ORM with automated demo data seeding on H2 (in-memory or file-based).
- **Serialization**: Native JSON handling via `kotlinx.serialization` with shared DTOs in `core`.
- **Interactive API Testing**: Ready-to-use HTTP requests in `server/test/http-requests/` for direct execution via IntelliJ IDEA's HTTP Client.
- **Clients**: one Compose Multiplatform UI (`app/shared`) running on Android, desktop, web (Kotlin/Wasm) and as an iOS skeleton, sharing its API contracts with the server via `core`.

---

### Quick Start

This project uses the official Kotlin Toolchain wrapper (no Gradle installation required):

```bash
# Run automated tests across all modules
./kotlin test          # Linux / macOS
.\kotlin.bat test      # Windows

# Run the backend server (starts on http://localhost:8080)
./kotlin run -m server       # Linux / macOS
.\kotlin.bat run -m server   # Windows

# Run the client apps (Android and desktop use the hosted server on Nodge)
./kotlin run -m desktopApp --jvm-args='--enable-native-access=ALL-UNNAMED'                  # Desktop
INCIDENT_SERVER_URL=http://127.0.0.1:8080 ./kotlin run -m desktopApp --jvm-args='--enable-native-access=ALL-UNNAMED'   # Desktop with the local server
./kotlin run -m webApp --port 8081          # Web: open http://127.0.0.1:8081 for the local server (8080),
                                            # or http://127.0.0.1:8081/?server=https://incident-app.hosting.nodge.ai
./kotlin build -m androidApp                # Android APK
# iOS (macOS only): open app/iosApp/module.xcodeproj in Xcode

# Run the live SSE incident dashboard
./kotlin run -m dashboard    # Linux / macOS
.\kotlin.bat run -m dashboard # Windows
```

#### Web + MapLibre Compose

The Kotlin Toolchain Wasm import-map generator currently treats pnpm's `.bin` directory as a package and does not include JavaScript embedded in MapLibre's Wasm library or the `pbf` transitive dependencies. If a web build fails with `Module .bin not found`, remove that generated directory and retry:

```powershell
.\kotlin.bat build -m webApp -p wasmJs
Remove-Item -Recurse -Force build\tasks\_webApp_npmInstallWasmJs\node_modules\.bin
.\kotlin.bat build -m webApp -p wasmJs
```

```bash
./kotlin build -m webApp -p wasmJs
rm -rf build/tasks/_webApp_npmInstallWasmJs/node_modules/.bin
./kotlin build -m webApp -p wasmJs
```

`app/webApp/update-dist.sh` retries the release build this way automatically when its first attempt fails. After changing the MapLibre Compose version or its Wasm npm dependencies, build the web app once and run `& .\app\webApp\update-maplibre-js.ps1` (Windows) or `sh app/webApp/update-maplibre-js.sh` (Linux/macOS). The script refreshes the checked-in JavaScript assets and the single static import map in `app/webApp/resources/index.html`; it is required because the generated loader currently misses these modules and multiple import maps are not reliably supported by browsers. This is a workaround for current Kotlin Toolchain behavior; an upstream fix would let us remove it.

#### Android emulator / device networking

To use a server on your own computer from the Android app, set `server_url` in `app/androidApp/res/values/config.xml`.
With `http://10.0.2.2:8080` the emulator reaches the host machine directly. With `http://127.0.0.1:8080`,
`127.0.0.1` is the emulator or USB device itself, so port 8080 must be tunnelled to the host with `adb reverse`.
Without it, login fails with a network error.

```bash
adb reverse tcp:8080 tcp:8080                                                   # Linux / macOS
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8080 tcp:8080   # Windows (PowerShell)

adb reverse --list   # verify: should show "tcp:8080 tcp:8080"
```

The tunnel is lost whenever the emulator/device or the adb server restarts, so run the command again after each restart.

---

### Configuration

**Server** (environment variables, see `server/resources/application.conf`):

| Variable | Default | Purpose |
|:---|:---|:---|
| `DEVELOPMENT` | `true` | Set to `false` in production: the server then refuses to start without a strong `JWT_SECRET` |
| `JWT_SECRET` | development value | Secret for signing tokens; at least 32 random characters in production |
| `LICENSE_PLATE_RETENTION_DAYS` | `30` | License plates (personal data) are removed this many days after an incident was resolved |
| `DATABASE_URL` | `jdbc:h2:file:./data/incidents;AUTO_SERVER=TRUE` | JDBC url; H2 and PostgreSQL are supported, e.g. `jdbc:postgresql://localhost:5432/incidents` |
| `DATABASE_USER` / `DATABASE_PASSWORD` | empty | Credentials of the database |
| `WEB_DIR` | empty | Folder with the built web app (`./kotlin build -m webApp -v release` → `build/tasks/_webApp_buildWasmJsAppWasmJsRelease`) to serve at `/`; empty serves only the API |
| `EXPOSED_LOG_LEVEL` | `INFO` | Set to `DEBUG` to log every SQL query with its values (local debugging only: the values include personal data) |
| `ANTHROPIC_API_KEY` | not set | Key for the Claude API (AI features below); without it those endpoints answer `503` and the rest works as usual |

By default the server stores its data in `data/incidents.mv.db` (H2). The schema is managed by Flyway, with migrations per database: every schema change is a new `V<n>__description.sql` in both `server/resources/db/migration/h2` and `.../postgresql`, together with the change of the Exposed table. The PostgreSQL tests only run when `POSTGRES_TEST_URL` (and `POSTGRES_TEST_USER`/`POSTGRES_TEST_PASSWORD`) point to an empty test database; otherwise they are skipped. Delete the `data/` folder to start again with only the demo data.

**Client apps**: the hosted server runs on Nodge at `https://incident-app.hosting.nodge.ai` (`ServerConfig.HOSTED_SERVER_URL`); on the free tier it sleeps when unused, and the first request wakes it in about half a minute. Its data is its own PostgreSQL database, separate from a local server's `data/` folder, and its AI features need `ANTHROPIC_API_KEY` as a secret runtime setting in the Nodge portal. Android reads the backend address from `server_url` in `app/androidApp/res/values/config.xml` (the Nodge server; for a local server use `http://10.0.2.2:8080`, the host machine as seen from the emulator, or the computer's network address on a real phone). The desktop app uses the Nodge server, or the `INCIDENT_SERVER_URL` environment variable. The web app on the development web server (port 8081) calls the local server on port 8080 of the same host; `?server=<url>` in the address picks another server, but only on a page served from `localhost`/`127.0.0.1`, so a link can never send someone's password to a server of the link's choosing. Served from elsewhere, it calls the address it came from. The server allows the web app with CORS (every origin in development, see `Application.kt`). A server that serves the web app itself (`WEB_DIR`) makes the web app use that server's own address. The Nodge image includes the web app from `app/webApp/dist`, so on Nodge it runs at the server's own address (`https://incident-app.hosting.nodge.ai`).

**Deployment** (`Dockerfile`, `.dockerignore`, `docker-compose.app.yml`, `.nodge/pipeline.yml`): the image builds and tests the server and serves the web app from `app/webApp/dist`. Building the web app inside the image runs out of the Nodge build runner's disk, so `app/webApp/dist` is built locally from the committed code with `sh app/webApp/update-dist.sh`. `app/webApp/dist` is build output and is not committed (see `.gitignore`): run `update-dist.sh` before every image build, otherwise the build fails at `COPY app/webApp/dist`. `docker-compose.app.yml` runs the image in production mode with PostgreSQL.

**Sessions**: logging in returns a short-lived access token (1 hour) and a refresh token (30 days). The app sends the access token with every request; on a `401` it trades the refresh token at `POST /api/auth/refresh` for a new pair and repeats the request once. Changing the password invalidates all refresh tokens.

**Incident photos** are private: `GET /api/incidents/{id}/images/{file}` only serves them to the reporter and to officials (the app adds the token to image requests too). Photos can be added by the reporter, an official, or within 15 minutes after an anonymous report. Uploaded files that no incident refers to are removed periodically.

**Rate limits** per IP address: login and refresh 10/min, vehicle lookups 30/min, new reports 10/min, photo uploads 30/min. AI endpoints 20/min.

**Offline use** (Android, desktop and web; iOS is a skeleton): every supported app keeps a local copy of the incidents in a Room 3 database (SQLite): an app file on Android, `~/.incident-demo/incidents.db` on desktop, the browser's Origin Private File System on the web (`app/webApp/resources/sqlite-worker.js` with the SQLite Wasm build in `app/webApp/resources/sqlite`). When the server cannot be reached the app shows that copy, and new reports, edits, status/priority changes, deletions and photos are applied locally and queued (`app/shared/src/core/offline`). As soon as the server answers again the queue is sent in order. Conflicts: before an offline change is sent the incident is fetched; if it was changed or deleted on the server in the meantime, the server wins and the app lists the changes that were not applied. Logging out removes the local copy (the app asks first when changes were not sent yet); another user logging in on the same device never sees or sends the previous user's data. User management and the profile still need a connection. On the web, only the API may be unreachable: loading the page itself needs the web server (no service worker), and the local database is used by one browser tab at a time.

**Client code layout** (`app/shared/src`, package `incident.client`): one folder per feature, each with `data` (API, repository) and `ui` (screens, ViewModels, components): `auth` (login, registration), `users` (profile, user management), `incidents` (reporting, own reports, shared incident components such as the map), `management` (incident list, map and detail for officials), `statistics`, `ai`. Shared client code lives in the `core` folder (package `incident.client.core`, not to be confused with the `core` module): `network` (HTTP, session, `ApiResult`), `offline` (Room database and sync), `platform` (the `expect` declarations and platform interfaces), `designsystem` (theme, icons, generic components), `ui` (`BaseViewModel`) and `util`. `navigation`, `di` and `App.kt` tie it together. Platform code mirrors the same folders under `src@android`, `src@jvm`, `src@wasmJs`, `src@ios` and `src@nonAndroid` (desktop and web/iOS).

**AI features** (officials and admins), with Claude Opus 5.5 through the official Anthropic Java SDK (`server/src/ai`); the apps never call Claude themselves:

- `GET /api/incidents/{id}/similar?language=nl` - incidents about the same problem. The server selects candidates (within 1 km or with the same license plate, reported within 180 days, the nearest 25) and Claude decides which are about the same problem and why. Shown automatically on the incident detail screen.
- `POST /api/statistics/analysis` - Claude writes an analysis of the current statistics (the same figures as the statistics screen). Started with a button on the statistics screen.

Sent to Claude: category, status, description, report date, distance and license plate of the incidents; never the reporter (name, e-mail), photos or exact coordinates. For the analysis only aggregate figures. Answers are cached on the server until the incident, its candidates or the figures change. A refused request falls back to another model server-side (`fallbacks: "default"`).

---

### Feature Modules (`server`)

| Module / Feature | Description |
|:---|:---|
| `incident.server.users.UsersModule` | Registration, user profile management, role inspection |
| `incident.server.auth.AuthModule` | Login and JWT token issuance |
| `incident.server.incidents.IncidentsModule` | Incident reporting, updates, status lifecycle, image upload management |

[kotlin-url]: https://kotlinlang.org
[ktor-url]: https://ktor.io
[compose-url]: https://www.jetbrains.com/compose-multiplatform/
[toolchain-url]: https://kotlin-toolchain.org/dev/

[Compose]: https://img.shields.io/badge/Compose-1.13.0-blue.svg?logo=jetpackcompose

[Kotlin]: https://img.shields.io/badge/Kotlin-2.5.0-blue.svg?logo=data:image/svg+xml;base64,PHN2ZyB2aWV3Qm94PSIwIDAgMjAuNTU0IDIwLjU0MyIgeG1sbnM9Imh0dHA6Ly93d3cudzMub3JnLzIwMDAvc3ZnIj48cmFkaWFsR3JhZGllbnQgaWQ9ImEiIGN4PSIyMi40MzIiIGN5PSIzLjQ5MyIgcj0iMjEuNjc5IiBncmFkaWVudFRyYW5zZm9ybT0ibWF0cml4KDEuMDg1NiAwIDAgMS4wODU2IC00LjQ4NDIgLTIuOTUxMSkiIGdyYWRpZW50VW5pdHM9InVzZXJTcGFjZU9uVXNlIj48c3RvcCBzdG9wLWNvbG9yPSIjZTQ0ODU3IiBvZmZzZXQ9Ii4wMDMiLz48c3RvcCBzdG9wLWNvbG9yPSIjYzcxMWUxIiBvZmZzZXQ9Ii40NjkiLz48c3RvcCBzdG9wLWNvbG9yPSIjN2Y1MmZmIiBvZmZzZXQ9IjEiLz48L3JhZGlhbEdyYWRpZW50PjxwYXRoIGQ9Im0yMC41NTQgMjAuNTQzaC0yMC41NTR2LTIwLjU0M2gyMC41NTRsLTEwLjQ4OSAxMC4xMTl6IiBmaWxsPSJ1cmwoI2EpIi8+PC9zdmc+
[Ktor]: https://img.shields.io/badge/Ktor-3.6.2-blue.svg?logo=data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCA0OCA0OCI+PGxpbmVhckdyYWRpZW50IGlkPSJnIiB4MT0iMSIgeTE9IjE3IiB4Mj0iMzEiIHkyPSI0NyIgZ3JhZGllbnRVbml0cz0idXNlclNwYWNlT25Vc2UiPjxzdG9wIG9mZnNldD0iMCIgc3RvcC1jb2xvcj0iIzZiNTdmZiIvPjxzdG9wIG9mZnNldD0iLjUiIHN0b3AtY29sb3I9IiNmZjQ1ZWQiLz48c3RvcCBvZmZzZXQ9IjEiIHN0b3AtY29sb3I9IiNkZDEyNjUiLz48L2xpbmVhckdyYWRpZW50PjxwYXRoIGQ9Im00OCAzMi0xNiAxNkwwIDE2IDE2IDAgNDggMzJ6IiBmaWxsPSJ1cmwoI2cpIi8+PHBhdGggZD0iTTMyIDE2SDE2djE2aDE2eiIgZmlsbD0iIzAwMCIvPjwvc3ZnPg==
[Kotlin Toolchain]: https://img.shields.io/badge/Kotlin_Toolchain-0.15-blue.svg?logo=data:image/svg+xml;base64,PHN2ZyB3aWR0aD0iNDAiIGhlaWdodD0iNDAiIHZpZXdCb3g9IjAgMCA0MCA0MCIgZmlsbD0ibm9uZSIgeG1sbnM9Imh0dHA6Ly93d3cudzMub3JnLzIwMDAvc3ZnIj4KPHBhdGggZD0iTTM2IDM2SDRMMjYuMjExNyA0SDM1Ljk3NzhMMzYgMzZaTTI2LjA2NjYgMTkuNjA4M0wyMS40NDM5IDI2LjI2ODFIMjYuMDY2NlYxOS42MDgzWiIgZmlsbD0idXJsKCNwYWludDBfbGluZWFyXzM3NzJfMTU0KSIvPgo8ZGVmcz4KPGxpbmVhckdyYWRpZW50IGlkPSJwYWludDBfbGluZWFyXzM3NzJfMTU0IiB4MT0iMTEuODcwMyIgeTE9IjExLjg3NzgiIHgyPSIzNi4yOTAzIiB5Mj0iMzYuMjg3MSIgZ3JhZGllbnRVbml0cz0idXNlclNwYWNlT25Vc2UiPgo8c3RvcCBvZmZzZXQ9IjAuMjEyMTciIHN0b3AtY29sb3I9IiMzQkVBNjIiLz4KPHN0b3Agb2Zmc2V0PSIwLjc1MjU0IiBzdG9wLWNvbG9yPSIjMDg3Q0ZBIi8+CjwvbGluZWFyR3JhZGllbnQ+CjwvZGVmcz4KPC9zdmc+Cg==
