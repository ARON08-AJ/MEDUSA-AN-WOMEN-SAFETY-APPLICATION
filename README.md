# MEDUSA - Women Safety EPS

MEDUSA is a women safety project built around an Edge Protection System (EPS). The codebase now has two active user-facing versions and one separate backend service:

- A Kotlin Android app in `android/`
- A browser website in `website/`
- A Kotlin backend service in `kotlin-backend/`

The old Python backend files remain in `backend/` only as legacy reference material. The active backend for the Kotlin app is the separate Kotlin service.

## Project Story

The project started as a women safety platform with a Python backend and a browser-based web app. It then expanded into a Kotlin Android app and was later migrated so the backend logic could live in Kotlin as well.

Today, the repository keeps the same product idea, but with a clearer split:

- The Android Kotlin app is the primary mobile experience.
- The website remains its own browser experience and keeps its existing flow.
- The Kotlin backend mirrors the old API surface and handles server-side persistence and integrations.
- The legacy Python backend is preserved only so the original FastAPI implementation can still be inspected.

## How The Project Flows

### Android flow

1. The user opens the Kotlin Android app.
2. The app starts in a standalone, local-first mode by default.
3. The user signs in, registers, or continues as a guest depending on the flow.
4. The app shows the map, route search, live safety monitoring, emergency contacts, and SOS actions.
5. When backend sync is enabled, the app talks to the Kotlin backend for auth, contacts, route analysis, and SOS-related server work.
6. The app still keeps its core usability even when the backend is unavailable.

### Website flow

1. The user opens the browser website.
2. `website/server.py` serves the HTML, CSS, and JavaScript frontend.
3. That Python server also handles the website’s own API routes, auth, contacts, search, geocoding, route analysis, and SOS flow.
4. The website uses localStorage and a service worker so the browser experience still works with fallback behavior.
5. This website flow stays as it was; it is not forced through the Kotlin backend.

### Kotlin backend flow

1. The Android app or a container deployment calls the Kotlin backend in `kotlin-backend/`.
2. `Application.kt` starts the Ktor server and registers the API routes.
3. `DatabaseManager.kt` stores users, sessions, contacts, decisions, and summaries in SQLite.
4. `AnalysisService.kt`, `GeoSearchService.kt`, and `SosEmailService.kt` provide the safety analysis, search, geocoding, place lookup, and emergency email behavior.
5. The backend can optionally serve the website static files if `WEBSITE_DIR` is configured.

### Legacy Python backend flow

1. The old Python FastAPI backend still exists in `backend/`.
2. It represents the original server-side implementation used before the Kotlin migration.
3. It is no longer the active backend for the Kotlin app.
4. It is kept for reference, comparison, and historical context.

## Repository Layout

```text
WOMEN SAFETY/
|-- android/                  Kotlin Android app
|   |-- app/                  Main Android application module
|   |-- build.gradle.kts      Android build configuration
|   `-- settings.gradle.kts
|
|-- kotlin-backend/           Active Kotlin backend service
|   |-- src/main/kotlin/      Ktor app, API models, services, and storage
|   |-- build.gradle.kts      Backend build configuration
|   |-- Dockerfile            Backend container image
|   `-- README.md             Backend-specific notes
|
|-- website/                  Independent browser app
|   |-- index.html            Main UI shell
|   |-- styles.css            Web styling
|   |-- app.js                Route and safety logic
|   |-- auth.js               Login/register/logout flow
|   |-- sos.js                Emergency contacts and SOS flow
|   |-- sw.js                 Service worker for offline support
|   `-- server.py             Local website server
|
|-- backend/                  Legacy Python backend
|   |-- app/                  Old FastAPI API layer and services
|   |-- requirements.txt      Python dependencies
|   |-- venv/                 Legacy Python virtual environment
|   `-- README.md             Legacy backend notes
|
|-- docker-compose.yml        Optional Kotlin backend container setup
|-- QUICKSTART.md             Older short setup guide
|-- DEPLOYMENT.md             Older deployment notes
`-- README.md                 This project overview
```

## What Each Part Does

### Kotlin Android app

The Android app is a real Kotlin application, not a wrapper around the website. It uses Jetpack Compose, Material 3, Maps, Room, Retrofit, coroutines, and ViewModel-backed UI state.

Main responsibilities:

- Standalone by default through `STANDALONE_MODE=true`
- Local-first auth and contacts
- Route planning and map interaction
- Safety analysis and journey monitoring
- Emergency contacts and SOS escalation
- Offline cache through Room
- Optional sync to the Kotlin backend when you want server-backed flows

The Android app’s main entry point is the Kotlin activity in `android/app/src/main/java/com/womensafety/eps/ui/MainActivity.kt`.

### Website

The website is a separate browser application. It is not FastAPI-based; it is served by the Python `http.server`-style script in `website/server.py` and uses JavaScript for its client behavior.

Main responsibilities:

- Browser-first route and safety experience
- Auth, contacts, route analysis, and SOS flows in the browser
- Service worker support for offline use
- localStorage fallback when network services are unavailable
- Optional API proxying and static serving from the website server itself

Important website files:

- `website/index.html`
- `website/app.js`
- `website/auth.js`
- `website/sos.js`
- `website/sw.js`
- `website/server.py`

### Kotlin backend

The Kotlin backend is the active server-side implementation for the Kotlin app. It is a Ktor/JVM service that mirrors the old backend behavior but does not depend on Python.

Main responsibilities:

- Auth, session, and contact storage in SQLite
- Route analysis and cached decisions
- Home feed generation
- Search, geocoding, reverse geocoding, and nearby place lookups
- SOS email support
- Optional static hosting for the website

Important backend files:

- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/Application.kt`
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/DatabaseManager.kt`
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/service/AnalysisService.kt`
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/service/GeoSearchService.kt`
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/service/SosEmailService.kt`

### Legacy Python backend

The legacy Python backend is still present for reference, but it is no longer the active backend for the Kotlin app.

What is still in there:

- `backend/app/main.py` and the FastAPI app setup
- `backend/app/api/v1/` route and schema modules
- `backend/app/services/` business logic from the original Python stack
- `backend/requirements.txt`
- `backend/venv/` and other local Python runtime artifacts

If you are developing the Kotlin path, treat this folder as archived Python history rather than the live service.

## Current Status

The Kotlin Android app is already functional as a standalone app. The remaining work is mainly polish, parity, and deployment hardening.

The Kotlin backend has been separated into its own folder and builds successfully.

The website flow still works as its own independent browser app.

## Local Setup

### 1. Android app

```bash
cd android
.\gradlew.bat assembleDebug
```

### 2. Website app

```bash
cd website
python server.py
```

Open:

```text
http://localhost:3000
```

### 3. Kotlin backend

Use JDK 17 and Gradle 8.8 or later.

```bash
cd kotlin-backend
gradle build
gradle run
```

### 4. Docker backend stack

```bash
docker compose up --build
```

This starts the Kotlin backend service in `kotlin-backend/` and mounts the website folder for optional static hosting.

## Key API Surface

### Kotlin backend

- `GET /health`
- `GET /api/v1/health`
- `POST /api/v1/home-feed`
- `POST /api/v1/analyze-route`
- `POST /api/v1/scrape-route`
- `POST /api/v1/get-cached-analysis`
- `POST /api/v1/submit-local-summary`
- `POST /api/auth/register`
- `POST /api/auth/login`
- `POST /api/auth/logout`
- `GET /api/auth/me`
- `GET /api/contacts`
- `POST /api/contacts`
- `DELETE /api/contacts/{id}`
- `GET /api/search`
- `GET /api/geocode`
- `GET /api/reverse-geocode`
- `GET /api/places`
- `POST /api/places-bulk`
- `POST /api/analyze`
- `POST /api/sos/email`
- `GET /api/ors`
- `POST /api/ors`

### Website server

The browser app uses the routes in `website/server.py` for its own `/api/*` flow. The website does not need the Kotlin backend for its current behavior.

## Configuration

### Android

- `android/app/build.gradle.kts` keeps `STANDALONE_MODE=true` by default
- `android/local.properties` can hold cloud AI and map keys for development

### Kotlin backend

Important environment variables:

- `PORT`
- `SQLITE_PATH`
- `WEBSITE_DIR`
- `NVIDIA_API_KEY`
- `NVIDIA_BASE_URL`
- `NVIDIA_ANALYSIS_MODEL`
- `NVIDIA_WEB_MODEL`
- `ORS_API_KEY`
- `MAILJET_API_KEY`
- `MAILJET_SECRET_KEY`
- `MAILJET_FROM_EMAIL`
- `MAILJET_FROM_NAME`
- `ALLOWED_ORIGINS`

### Website server

The browser server keeps its own Python-side settings inside `website/server.py`, including SQLite path, API keys, and proxy behavior.

## Why The Folders Look Mixed

The repository now has a cleaner split:

- `kotlin-backend/` owns the active Kotlin backend source and build files.
- `backend/` keeps the archived Python FastAPI code, its virtual environment, and its old deployment notes.
- `website/` keeps the browser app and its own Python server.

So if you see Python files or `venv` under `backend/`, that is legacy code, not part of the Kotlin service.

## Project Notes

- The Android app and the website are separate clients.
- The Kotlin backend is a separate service in `kotlin-backend/` and can be used when you want compatible APIs or container deployment.
- The legacy Python backend stays in `backend/` for reference only.
- The Kotlin app is already usable now; remaining work is mostly polish, parity, and deployment hardening.

## Reference Files

- Kotlin backend guide: [kotlin-backend/README.md](kotlin-backend/README.md)
- Legacy Python backend guide: [backend/README.md](backend/README.md)
- Website server: [website/server.py](website/server.py)
- Android app entry point: [android/app/src/main/java/com/womensafety/eps/ui/MainActivity.kt](android/app/src/main/java/com/womensafety/eps/ui/MainActivity.kt)
- Kotlin backend entry point: [kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/Application.kt](kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/Application.kt)

## License

Educational project for academic use.