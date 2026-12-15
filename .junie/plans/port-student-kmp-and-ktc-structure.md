---
sessionId: session-261215-072410-pl17
---

# Requirements

### Overview & Goals
Two goals, done in this order:
1. **Bring in the student's extensions** from `ThijsLammerts/incident-app`. The Android-only client becomes a Compose Multiplatform client for **Android, desktop (JVM) and web (Wasm)**, and the server gains the new backend features.
2. **Switch to the recommended KMP-KTC layout** from `pjfmast/template-kmp-ktc`: all client platforms go under `app/`, `shared` becomes `core`, a new `app/shared` holds the shared UI, and an **iOS skeleton** is added.

Your three assumptions are confirmed by the template's `project.yaml`, which lists `app/androidApp`, `app/desktopApp`, `app/iosApp`, `app/shared`, `app/webApp`, `core` and `server`.

### Scope
#### In Scope
- **Core app features:**
  - offline sync (Room3 and SQLite)
  - statistics screen
  - vehicle lookup through RDW (license plate)
  - Android Keystore token encryption
  - `PasswordHasher`
  - `IncidentFilter` and `IncidentMaintenance`
  - CORS and compression on the server
- **AI features:** Claude similar incidents and statistics analysis, with `FakeAiAssistant` as the default and in tests.
- **Flyway migrations** for H2 and PostgreSQL, with PostgreSQL for production.
- **Docker and pipeline:** `Dockerfile`, `.dockerignore`, `docker-compose.app.yml`, `.nodge/pipeline.yml`, `update-dist.sh`.
- The student's client and server tests.
- Your current local work: committed by you as a baseline before implementation starts, then reapplied on top of the student's code.
- **New layout:**
  - `core`, `app/shared`, `app/androidApp`, `app/desktopApp`, `app/webApp`, `app/iosApp`
  - `dashboard` and `server` stay at the top level
- iOS targets in `core` and `app/shared`, with minimal iOS implementations.

#### Out of Scope
- The committed `web/dist` build output (it is generated locally by `update-dist.sh` and not committed in this change).
- A full iOS experience: no camera or photo picker and no MapLibre on iOS (the OpenStreetMap tile map is used instead).
- New features beyond what the student built.

### User Stories
- As a **teacher**, I want the demo project to contain the student's multiplatform client and backend features, so that students start from the most complete reference.
- As a **student**, I want the project to follow the same `app/ + core + server` layout as the course template, so that I recognise the structure.
- As a **user**, I want to report and manage incidents from Android, desktop or a browser, so that the platform I use doesn't matter.

### Functional Requirements
- `project.yaml` lists `app/androidApp`, `app/desktopApp`, `app/iosApp`, `app/shared`, `app/webApp`, `core`, `dashboard` and `server`.
- `core` contains all DTOs. The student's new ones are `AiDto`, `IncidentStatistics` and `VehicleDto`. It targets `jvm`, `android`, `iosArm64`, `iosSimulatorArm64` and `wasmJs`.
- `app/shared` contains all screens, ViewModels, repositories, offline sync and DI. The platform apps are thin launchers.
- The server keeps all existing endpoints and adds the AI, vehicle, statistics and maintenance endpoints and the Flyway migrations. By default it runs on in-memory H2 with the fake AI assistant.
- The server serves the built web app at `/` when `WEB_DIR` / `webDir` points to the web build.
- Your newer library versions win over the student's: Ktor 3.6.1, Exposed 1.6.1, logback 1.6.6, H2 2.5.252, toolchain 0.15.0.

### Non-Functional Requirements
- Every module except iOS builds on Windows with `.\kotlin.bat`.
- iOS can only be compiled on macOS. On Windows it is configured but not built.

# Technical Design

### Current Implementation
- **Your repo:**
  - `project.yaml` lists the modules `android`, `dashboard`, `server` and `shared`.
  - `android/` is an `android/app` containing the whole client: Koin, Ktor OkHttp, Navigation3, DataStore, MapLibre and screens/viewmodels under `incident.android.*`.
  - `shared/` is a `lib` for `[jvm, android]` with DTOs in `incident.shared.*`.
  - `server/` is a Ktor 3.6.1 `jvm/app` with Exposed, H2, JWT and SSE.
  - `dashboard/` is a JVM console tool.
  - There are about 315 lines of uncommitted changes:
    - `android/.../IncidentMap.kt`, `ReportIncidentScreen.kt`, several viewmodels, `strings.xml`
    - `server/src/core/CrudRepository.kt`, `incidents/IncidentService.kt`, `ExposedIncidentRepository.kt`, `IncidentRoutes.kt`, `users/ExposedUserRepository.kt`
    - `libs.versions.toml`, the `kotlin`/`kotlin.bat` wrapper
- **Student's repo:**
  - It shares **no git history** with yours (it started from a snapshot import), so the code is ported file by file, not merged.
  - Modules: `client` (a KMP `lib` for `[android, jvm, wasmJs]` with alias `nonAndroid: [jvm, wasmJs]` and source sets `src@android`, `src@jvm`, `src@nonAndroid`, `src@wasmJs`), thin `android`, `desktop` and `web` launchers, `shared` (now including `wasmJs`), `server` and `dashboard`.
- **Template:**
  - Modules reference each other with root-relative paths (`//core`, `//app/shared`).
  - `core` and `app/shared` are `kmp/lib` for `[jvm, android, iosArm64, iosSimulatorArm64, wasmJs]`.
  - The launchers are `android/app`, `jvm/app`, `wasm-js/app` and `ios/app`.

### Key Decisions
1. **Two phases, following your order.** Phase A ports the student's work into the old layout (`client`, `android`, `desktop`, `web`, `shared`), so there is a checkpoint that matches the student's repo and can be verified on its own. Phase B then moves modules to the template layout. Moving folders separately from porting code keeps both diffs easy to review.
2. **Commit first, then reapply.** You commit your local work yourself as the baseline (the 24 modified files; `uploads/` is gitignored; including `.junie/` is optional). Implementation starts from that commit. Then each local change is checked against the student's version of the same file:
   - Server fixes (`CrudRepository`, `IncidentService`, repositories, routes) are merged into the student's files.
   - Client changes (`IncidentMap`, `ReportIncidentScreen`, viewmodels, strings) are reapplied in the matching files in the shared client (`src@android/.../IncidentMap.android.kt`, `incidents/ui/ReportIncidentScreen.kt`, the viewmodels, compose resources) wherever the student hasn't already covered them.
3. **Version merge.** Start from the student's `libs.versions.toml` (it has all the new libraries). Then restore your newer versions (Ktor 3.6.1, Exposed 1.6.1, logback 1.6.6, H2 2.5.252, datastore 1.3.0, and others) and keep your 0.15.0 wrapper. `ktor.version` in the `module.yaml` files becomes `3.6.1`.
4. **Module mapping in Phase B:** `shared`→`core`, `client`→`app/shared`, `android`→`app/androidApp`, `desktop`→`app/desktopApp`, `web`→`app/webApp`, plus a new `app/iosApp` from the template. `dashboard` stays at the top level and depends on `//core`.
5. **Packages.** `incident.shared.*` becomes `incident.core.*` to match the module name. This is a mechanical import update in core, server, dashboard and app/shared. The client packages `incident.client.*` stay as they are, because renaming about 90 files gains nothing.
6. **iOS skeleton:**
   - Extend the `nonAndroid` alias to `[jvm, wasmJs, iosArm64, iosSimulatorArm64]`, so iOS reuses the OpenStreetMap tile map, theme, plain-text token storage and `PlatformUi` implementations.
   - Add `src@ios` with the remaining platform-specific pieces: `ioDispatcher`, a `createHttpClient` using the Darwin engine, a `platformModule` with key-value storage on `NSUserDefaults` and a Room database builder with bundled SQLite, a no-op `rememberPhotoPicker`, `photoImageModel`, and `IncidentDatabaseConstructor` (generated by KSP).
7. **Web build output is not committed.** `Dockerfile` copies `app/webApp/dist`, which `app/webApp/update-dist.sh` builds with `-m webApp`. `dist/` goes into `.gitignore`.

### Proposed Changes
- **Phase A, backend and DTOs:**
  - Port the student's `shared/src/{ai/AiDto, incidents/IncidentStatistics, vehicles/VehicleDto}.kt` and the `IncidentDto` changes, and add `wasmJs` to `shared/module.yaml`.
  - Port into `server/src`: `ai/*`, `vehicles/*`, `auth/PasswordHasher.kt`, `incidents/IncidentFilter.kt`, `incidents/IncidentMaintenance.kt`, `utils/ImageType.kt`, `utils/LicensePlateUtil.kt`, and the updated `Application.kt`, `Dependencies.kt`, `DatabaseFactory.kt`, routes, services and repositories.
  - Also port `server/resources/application.conf` and `db/migration/{h2,postgresql}/V1__*.sql`, `V2__*.sql`, plus all new tests in `server/test`.
  - Server `module.yaml` gains CORS, compression, Flyway, PostgreSQL, the Ktor client (CIO), `anthropic-java`, and the Jackson/Guava security pins.
- **Phase A, client:**
  - Create `client/` from the student's code (all of `src`, `src@*`, `test`, `test@jvm`).
  - Replace `android/` with the thin launcher (`MainActivity.kt`, `MainApplication.kt`, `res/`, `AndroidManifest.xml`).
  - Add `desktop/` and `web/` (`main.kt`, `index.html`, `styles.css`, `sqlite-worker.js`, `resources/sqlite/*`).
  - Remove the old `android/src/incident/android/{data,di,navigation,ui,util,viewmodel}` folders.
  - Port the student's `dashboard` changes.
  - Add `Dockerfile`, `.dockerignore`, `docker-compose.app.yml`, `.nodge/pipeline.yml`.
  - Merge the student's README sections (features, how to run each platform, AI key, PostgreSQL, Docker).
- **Phase B, restructure:**
  - Move folders with `git mv` to keep file history.
  - Rewrite `project.yaml` and every `module.yaml` to use `//` references and `kmp/lib` (see File Structure).
  - Update the paths in `Dockerfile`, `update-dist.sh`, `.gitignore` and the README.

### File Structure
```
project.yaml                 # app/androidApp, app/desktopApp, app/iosApp, app/shared, app/webApp, core, dashboard, server
libs.versions.toml           # merged catalog (+ ktor-client-darwin for iOS)
Dockerfile, .dockerignore, docker-compose.app.yml, .nodge/pipeline.yml
app/
  shared/                    # was client/  (kmp/lib; android, jvm, wasmJs, iosArm64, iosSimulatorArm64)
    module.yaml              # - //core: exported ; alias nonAndroid += ios
    src/ src@android/ src@jvm/ src@nonAndroid/ src@wasmJs/ src@ios/ (new)
    test/ test@jvm/
  androidApp/                # was android/ (thin shell: MainActivity, MainApplication, res, manifest)
  desktopApp/                # was desktop/ (main.kt)
  webApp/                    # was web/ (main.kt, resources/, update-dist.sh; dist/ gitignored)
  iosApp/                    # new, from template: module.yaml, src/{ViewController.kt, iosApp.swift, Info.plist, Assets.xcassets}, module.xcodeproj
core/                        # was shared/ (kmp/lib; packages incident.core.*)
dashboard/                   # depends on //core
server/                      # depends on //core
```

### Data Models / Contracts
Example module wiring in Phase B:
```yaml
# core/module.yaml
product:
  type: kmp/lib
  platforms: [ jvm, android, iosArm64, iosSimulatorArm64, wasmJs ]
dependencies:
  - $libs.kotlinx.datetime
settings:
  kotlin:
    serialization: json

# app/shared/module.yaml (excerpt)
product:
  type: kmp/lib
  platforms: [ android, jvm, wasmJs, iosArm64, iosSimulatorArm64 ]
aliases:
  - nonAndroid: [ jvm, wasmJs, iosArm64, iosSimulatorArm64 ]
dependencies:
  - //core: exported
dependencies@ios:
  - $libs.androidx.sqlite.bundled
  - $libs.ktor.client.darwin

# app/androidApp, desktopApp, webApp, iosApp
dependencies:
  - //app/shared
```

### Architecture Diagram
```mermaid
graph LR
  androidApp --> appShared[app/shared]
  desktopApp --> appShared
  webApp --> appShared
  iosApp --> appShared
  appShared --> core
  server --> core
  dashboard --> core
  appShared -. HTTP/SSE .-> server
  server -. serves dist .-> webApp
```

### Risks
- **iOS can't be verified on Windows.** The iOS source sets are written but not compiled here. Mitigation: keep iOS-specific code minimal and reuse the `nonAndroid` code.
- **Library versions on iOS.** Room3 KSP and MapLibre: MapLibre is only used in `src@android`. Room3 runs on iOS through KSP and the bundled SQLite driver.
- **Conflicting local changes.** Your uncommitted server changes may conflict with the student's rewrite of the same files. Resolve per file and keep both behaviours. The baseline commit makes everything recoverable.
- **Nodge pipeline needs `app/webApp/dist`.** Without the committed `dist`, the Docker image needs that folder first. The README documents running `update-dist.sh` before deploying.
- **Module names in commands.** After the move, `-m` uses the folder name (`androidApp`, `shared`, `core`). The README commands are updated to match.

# Testing

### Validation Approach
Use the Kotlin Toolchain wrapper on Windows after each phase. The server is checked with its existing and new tests, the client with the student's tests, and each platform with a build.

### Key Scenarios
- After the backend port: `.\kotlin.bat test -m server -p jvm` passes. This includes the old tests and the new ones: `AiTest`, `VehiclesTest`, `CachingVehicleRegistryTest`, `DatabaseMigrationTest`, `IncidentFilterTest`, `IncidentImagesTest`, `SecurityTest`, `LicensePlateRetentionTest`, `DemoIncidentsTest`, `DemoSimilarityCasesTest`. PostgreSQL tests skip when `POSTGRES_TEST_URL` is not set.
- After the client port: `.\kotlin.bat test -m client -p jvm` passes (including `OfflineSyncTest`). `.\kotlin.bat build -m android`, `-m desktop`, `-m web` and `-m dashboard` succeed.
- After the restructure: the same checks with the new names pass:
  - `test -m server -p jvm` and `test -m shared -p jvm`
  - `build -m core`, `-m androidApp`, `-m desktopApp`, `-m webApp`, `-m dashboard`
- The server starts (`.\kotlin.bat run -m server`) and `GET /` answers. This confirms the merged `application.conf` and Flyway on H2.

### Edge Cases
- No `incident.shared.` imports or `../shared` / `../client` references remain anywhere (checked by search).
- Your reapplied server fixes still have test coverage (`IncidentsTest`, `UsersTest`, `ExposedRepositoriesTest`).
- The iOS source sets have an `actual` for every `expect`. This is checked by comparing declarations, because iOS can't be compiled on Windows.

### Test Changes
- Add the student's `server/test/*` and `client/test`, `client/test@jvm` files, which move with the module to `app/shared/test*`.
- Update test imports after the `incident.core` package rename.
- No new tests for iOS.

# Delivery Steps

###   Step 1: Verify the baseline commit and merge the version catalog
Your baseline commit is confirmed, and the merged library versions are in place.

- Check with `git status` / `git log` that your baseline commit exists and that the source files have no uncommitted changes (the agent does not commit this itself).
- Use `git show --stat HEAD` on the baseline to write down the local changes to reapply later (server fixes, `IncidentMap`/`ReportIncidentScreen`/viewmodels/strings, `AuthApi`/`ApiUtils`/`PermissionHandler`).
- Merge `libs.versions.toml`:
  - Add the student's libraries: room3, androidx-sqlite (bundled/web), JetBrains lifecycle/navigation3, koin, maplibre, location, flyway, postgresql, anthropic-java, ktor-client-mock, coroutines, kotlinx-browser.
  - Keep your newer versions: Ktor 3.6.1, Exposed 1.6.1, logback 1.6.6, H2 2.5.252, datastore 1.3.0.
- Keep the 0.15.0 wrapper.

###   Step 2: Port the student's backend and DTO extensions
The server and shared modules have all of the student's backend features, with your local server fixes reapplied, and the server tests pass.

- `shared`:
  - Add `AiDto`, `IncidentStatistics` and `VehicleDto`, and update `IncidentDto`.
  - Add `wasmJs` to the platforms and set serialization to `json`.
- `server/src`:
  - Add `ai/*` (Claude and fake assistant), `vehicles/*` (RDW with caching and fake), `PasswordHasher`, `IncidentFilter`, `IncidentMaintenance`, `ImageType`, `LicensePlateUtil`.
  - Update `Application.kt` (CORS, compression, `staticFiles` for `webDir`), `Dependencies.kt`, `DatabaseFactory.kt` (Flyway, H2/Postgres), routes, services and repositories.
- `server/resources`:
  - Update `application.conf`.
  - Add `db/migration/{h2,postgresql}` V1/V2 scripts.
- Update `server/module.yaml` with the new dependencies and the security pins; Ktor version 3.6.1.
- Reapply your uncommitted fixes in `CrudRepository`, `IncidentService`, `ExposedIncidentRepository`, `IncidentRoutes` and `ExposedUserRepository` on top of the student's versions.
- Add all the student's server tests.
- Verify with `.\kotlin.bat test -m server -p jvm`.

###   Step 3: Port the student's multiplatform client, launchers and deployment files
Android, desktop and web run the shared Compose client in the old layout, and the Docker and pipeline files are in place.

- Add the `client/` module from the student's repo (all of `src`, `src@android`, `src@jvm`, `src@nonAndroid`, `src@wasmJs`, `test`, `test@jvm`). Ktor version 3.6.1.
- Replace `android/` with the thin launcher (`MainActivity`, `MainApplication`, `res`, manifest) and remove the old `incident.android.*` client code.
- Add `desktop/` (`main.kt`) and `web/` (`main.kt`, `index.html`, `styles.css`, `sqlite-worker.js`, `resources/sqlite/*`, `update-dist.sh`).
- Reapply your local `IncidentMap`, `ReportIncidentScreen`, viewmodel and string changes in the matching files in `client`, where they still add something.
- Port the `dashboard` changes.
- Add `Dockerfile`, `.dockerignore`, `docker-compose.app.yml` and `.nodge/pipeline.yml`, without committing `web/dist`.
- Update `project.yaml` with `client`, `desktop` and `web`.
- Merge the README sections.
- Verify:
  - `.\kotlin.bat test -m client -p jvm`
  - builds of `android`, `desktop`, `web` and `dashboard`

###   Step 4: Restructure to the KMP-KTC template layout
The project matches the template layout (`app/*`, `core`, `server`, `dashboard`), and every Windows-buildable module builds and passes its tests.

- Move folders with `git mv`: `shared`→`core`, `client`→`app/shared`, `android`→`app/androidApp`, `desktop`→`app/desktopApp`, `web`→`app/webApp`.
- Rename packages from `incident.shared.*` to `incident.core.*` and update imports in core, server, dashboard and app/shared.
- Rewrite `project.yaml` with the new module list.
- Update the `module.yaml` files:
  - `core` and `app/shared` become `kmp/lib`.
  - Dependencies use `//core` (exported from app/shared) and `//app/shared`.
  - `server` and `dashboard` depend on `//core`.
- Update `Dockerfile` (`COPY app/webApp/dist`), `app/webApp/update-dist.sh` (`-m webApp` and the task folder name), `.gitignore` (`app/webApp/dist`) and the README module names and commands.
- Verify:
  - `test -m server -p jvm` and `test -m shared -p jvm`
  - builds of `core`, `androidApp`, `desktopApp`, `webApp` and `dashboard`
  - a search shows no `../shared`, `../client` or `incident.shared.` references remain

###   Step 5: Add the iOS skeleton
iOS is configured as a fifth platform with an `app/iosApp` launcher and iOS implementations for every platform declaration.

- Add `iosArm64` and `iosSimulatorArm64` to the platforms of `core` and `app/shared`.
- Extend the `nonAndroid` alias to include the iOS targets.
- Add `dependencies@ios` for `ktor-client-darwin` and `androidx-sqlite-bundled`, and add `ktor-client-darwin` to the catalog.
- Add `app/shared/src@ios` with:
  - `ioDispatcher`
  - `createHttpClient` (Darwin engine)
  - `platformModule` (`NSUserDefaults` key-value store and Room builder)
  - a no-op `rememberPhotoPicker` and `photoImageModel`
  - `rememberOpenLanguageSettings` returning null
- Add `app/iosApp` from the template: `module.yaml` depending on `//app/shared`, `ViewController.kt` showing the shared `App()`, `iosApp.swift`, `Info.plist`, `Assets.xcassets`, `module.xcodeproj`.
- Add it to `project.yaml`.
- Check that every `expect` has an iOS `actual`, by comparing declarations.
- Re-run the Windows builds to confirm no regressions.
- Add a README note that iOS needs macOS to build.