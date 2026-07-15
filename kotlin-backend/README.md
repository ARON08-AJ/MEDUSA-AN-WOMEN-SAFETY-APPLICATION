# Women Safety EPS Kotlin Backend

This directory contains the Kotlin backend service for Women Safety EPS. It replaces the earlier Python API layer with a Ktor-based JVM service and is intentionally separate from the legacy Python backend in `../backend`.

## Features

- Ktor Netty server
- SQLite-backed auth, sessions, and emergency contacts
- Route analysis and cached safety decisions
- Home feed generation
- Search, geocoding, reverse geocoding, and nearby place lookups
- SOS email support through Mailjet
- Optional static hosting of the website folder when `WEBSITE_DIR` is configured

## Requirements

- JDK 17
- Gradle 8.8 or later
- SQLite file access
- Optional API keys for NVIDIA, ORS, and Mailjet integrations

## Run Locally

```bash
cd kotlin-backend
gradle build
gradle run
```

If you prefer Docker, run `docker compose up --build` from the repo root.

## Important Environment Variables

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

## API Summary

### Health and analysis

- `GET /health`
- `GET /api/v1/health`
- `POST /api/v1/home-feed`
- `POST /api/v1/analyze-route`
- `POST /api/v1/scrape-route`
- `POST /api/v1/get-cached-analysis`
- `POST /api/v1/submit-local-summary`

### Auth and contacts

- `POST /api/auth/register`
- `POST /api/auth/login`
- `POST /api/auth/logout`
- `GET /api/auth/me`
- `GET /api/contacts`
- `POST /api/contacts`
- `DELETE /api/contacts/{id}`

### Search and geodata

- `GET /api/search`
- `GET /api/geocode`
- `GET /api/reverse-geocode`
- `GET /api/places`
- `POST /api/places-bulk`
- `POST /api/analyze`
- `GET /api/ors`
- `POST /api/ors`

### SOS

- `POST /api/sos/email`

## Notes

- The backend stores data in SQLite by default.
- The website can still run independently through `website/server.py`.
- The Android app is standalone by default and does not require this backend for core usage.