# Women Safety EPS - Project Report

This document is a full project report for the current workspace state. It describes the Android Kotlin app, the website version, the active Kotlin backend, and the legacy Python backend that remains in the repository for reference.

## 1) Project Scope

Women Safety EPS is organized as four parts:

- Android Kotlin app in `android/`
- Browser website in `website/`
- Active Kotlin backend in `kotlin-backend/`
- Legacy Python backend in `backend/`

The Android app and the website are separate client experiences. The Kotlin backend is the active server-side implementation for the Kotlin app. The legacy Python backend is archived reference code and is not the primary runtime for the current Kotlin path.

## 2) Current Versions And Runtime Stack

| Area | Current version / runtime | What it does |
|---|---|---|
| Android app | `versionCode = 1`, `versionName = 1.0`, `compileSdk = 34`, `targetSdk = 34`, `minSdk = 24` | Mobile client for route planning, safety analysis, contacts, and SOS handling |
| Android build toolchain | Android Gradle Plugin `8.2.0`, Kotlin Android plugin `1.9.22`, Gradle wrapper `8.12` | Builds the Android app |
| Android UI stack | Jetpack Compose BOM `2024.02.02`, Compose compiler extension `1.5.8`, Material 3, ViewBinding, DataBinding | Drives the Android UI and screen logic |
| Android data and services | Room `2.6.1`, Retrofit `2.9.0`, OkHttp `4.12.0`, Lifecycle `2.7.0`, Coroutines `1.7.3`, Maps `18.2.0`, Location `21.1.0`, Media3 `1.3.1`, WorkManager `2.9.0` | Offline cache, API calls, maps, background tasks, and UI state |
| Kotlin backend | Kotlin JVM `1.9.24`, Ktor `2.3.12`, application version `1.0.0`, JDK `17`, Gradle `8.8+` | Active server for auth, contacts, analysis, geodata, and SOS email flows |
| Kotlin backend data stack | SQLite JDBC `3.46.1.0`, Jackson `2.17.2`, Jsoup `1.17.2`, Logback `1.5.6` | Persistence, JSON, scraping/parsing, and logging |
| Website | Static HTML/CSS/JS, Leaflet `1.9.4`, Google Fonts `Outfit` and `Inter`, asset cache busting such as `styles.css?v=19` and `auth.js?v=20` | Browser version of the safety route planner and SOS workflow |
| Website server | Python standard library `http.server`, `sqlite3`, `ssl`, `urllib`, `json` | Serves the browser app and handles the website API flow |
| Legacy Python backend | FastAPI `0.135.3`, Uvicorn `0.42.0`, SQLAlchemy `2.0.48`, Pydantic `2.12.5`, HTTPX `0.28.1` | Archived original backend implementation |

The full dependency pins live in the source files, especially `android/app/build.gradle.kts`, `kotlin-backend/build.gradle.kts`, and `backend/requirements.txt`.

## 3) System Architecture

```mermaid
flowchart LR
    A[Android Kotlin App] -->|optional sync| K[Kotlin Backend]
    A --> R[Room cache / local-first state]

    W[Website HTML/CSS/JS] --> S[website/server.py]
    S --> WS[(SQLite auth + contacts)]
    S --> O1[OpenRouteService]
    S --> N1[NVIDIA / AI analysis]
    S --> M1[Mailjet SOS email]

    K --> DB[(SQLite)]
    K --> O2[OpenRouteService]
    K --> N2[NVIDIA / AI analysis]
    K --> M2[Mailjet SOS email]
    K --> X[Optional website static hosting]

    L[Legacy Python backend] -. archived reference .-> B[backend/]
```

The important point is that there are two user-facing clients and two backend paths:

- The Android app can run in a standalone local-first mode and optionally sync with the Kotlin backend.
- The website runs through its own Python server and keeps its own browser flow.
- The Kotlin backend is the active server-side implementation used for the Kotlin app and container deployment.
- The legacy Python backend remains only as reference code.

## 4) End-To-End User Flow

### 4.1 Android app flow

1. The user opens the Android app.
2. The app checks auth state locally and then shows the auth dialog if needed.
3. The user can sign in, create an account, or continue in demo mode.
4. The user enters a start point and destination, or uses current location for the route search.
5. The app fetches route options and can compare route alternatives.
6. The selected route is analyzed for safety and the journey view becomes active.
7. The app shows journey status, segment progress, safe/caution/unsafe labels, and offline indicators when needed.
8. The user can open emergency contacts, call contacts, add/remove contacts, or trigger SOS.
9. SOS mode displays a countdown and emergency confirmation actions before alerting contacts.
10. The user can stop the journey or clear the route and return to planning.

### 4.2 Website flow

1. The user opens the browser website.
2. `website/server.py` serves the page and the browser loads the UI shell.
3. The auth modal appears and the user can sign in or create an account.
4. The user enters an origin and destination and can use current location for the start point.
5. The route is fetched, analyzed, and shown on the map with the results panel and summary cards.
6. The journey tracker shows the current segment, next segment, safety label, distance, ETA, and checkpoint count.
7. Emergency contacts can be managed from the website modal or from the header shortcut.
8. SOS mode displays a fullscreen alert overlay with a countdown, cancel action, and immediate send action.
9. The website falls back to localStorage and service worker support where browser-side fallback is needed.

### 4.3 Kotlin backend flow

1. The Kotlin backend starts with Ktor and Netty.
2. `Application.kt` registers routes for health, auth, contacts, analysis, geodata, places, search, and SOS.
3. `DatabaseManager.kt` manages SQLite-backed users, sessions, contacts, cached decisions, and summaries.
4. `AnalysisService.kt` produces route safety and home-feed style analysis.
5. `GeoSearchService.kt` handles geocoding, reverse geocoding, search, and nearby place lookups.
6. `SosEmailService.kt` prepares emergency email alerts.
7. Optional static hosting can expose the website folder when `WEBSITE_DIR` is set.

### 4.4 Legacy Python backend flow

1. The old Python backend remains in `backend/`.
2. It contains the original FastAPI-era implementation.
3. It is not the primary backend for the Kotlin app.
4. It is kept only for inspection, comparison, and reference.

## 5) Main Features By Layer

### Android app features

- Standalone local-first mode by default through `STANDALONE_MODE = true`
- Sign in, account creation, and demo mode
- Map-based route planning using Google Maps
- Route search with origin and destination autocomplete
- Route comparison and route picker support
- Safety analysis state with safe, caution, unsafe, and unknown labels
- Journey tracking with checkpoints and progress updates
- Emergency contacts management
- SOS countdown and emergency cancellation flow
- Offline cache through Room
- Runtime permission handling for location-based safety monitoring
- Optional backend sync when the server is available

### Website features

- Browser-native UI for the same safety route concept
- Dark glassmorphism design with Outfit and Inter typography
- Map background and route analysis panel
- Search/autocomplete inputs for origin and destination
- Journey tracker HUD with checkpoint and ETA details
- Auth modal with register and sign-in paths
- Emergency contacts modal with local fallback behavior
- SOS fullscreen overlay with countdown and emergency send action
- Service worker support for offline behavior
- localStorage fallback when the network or auth backend is unavailable

### Kotlin backend features

- SQLite-backed authentication and session management
- Emergency contacts CRUD
- Route analysis and cached analysis support
- Home feed generation
- Search, geocoding, reverse geocoding, and places lookup
- Bulk places handling and analysis endpoints
- SOS email support through Mailjet
- Optional website static hosting
- CORS, compression, logging, and structured JSON handling

### Shared safety concepts

- Safety states: Safe, Caution, Unsafe, Unknown
- Journey state: active or inactive
- Route segment state: current, next, checkpoint progress, and ETA
- Emergency state: SOS countdown, alert send, and cancel-before-send behavior
- Fallback state: offline mode or cached data

## 6) Data, Storage, And Integrations

### Storage

- Android uses Room for offline cache and local app state.
- The Kotlin backend uses SQLite for users, sessions, contacts, and cached analysis.
- The website server uses SQLite for its browser-auth and contacts state.
- The website also uses localStorage for fallback contact and auth behavior.

### External services

- OpenRouteService for routing and geocoding
- NVIDIA API for AI-based route safety analysis
- Mailjet for SOS email delivery
- Google Maps on Android
- Leaflet on the website
- Search and geodata sources where implemented in the backend codebase, including Nominatim, DuckDuckGo, news sources, and Overpass-based lookups

### Configuration points

- Android app configuration comes from `android/app/build.gradle.kts` and `android/local.properties`
- Kotlin backend configuration comes from environment variables such as `PORT`, `SQLITE_PATH`, `WEBSITE_DIR`, `NVIDIA_API_KEY`, `ORS_API_KEY`, and the Mailjet settings
- Website server configuration is embedded in `website/server.py` and uses its own SQLite path and external API settings

## 7) Visible Text Tags And UI Copy

### 7.1 Android app text copy

| Screen / area | Visible text tags and copy |
|---|---|
| App shell | Women Safety EPS; Safety route planner; Plan a safer trip, compare routes, and start tracking from one screen.; Start point; Destination; Find Route; OFFLINE MODE; No active journey; Analyze; Start; Stop |
| Auth dialog | Women Safety EPS; Secure sign-in or continue in demo mode; Sign In; Create Account; Username; Password; Choose a username (min 3 chars); Area / city (optional); Password (min 6 chars); Confirm password; No account? Explore the full UI in demo mode.; Continue as Demo; Your data is stored securely on the server |
| Route picker | Choose the safest route; Compare distance and travel time before you start.; Route A (Primary); Route B (Alternative); Back to map |
| Emergency contacts screen | Emergency Contacts; No emergency contacts added yet. Tap + to add your first contact.; Add Emergency Contact; Name; Phone Number; Email (optional); Relationship (e.g., Father, Friend); Add Contact; Cancel |
| Contact card | Contact Name; Relationship; +91 1234567890; email@example.com; Call; Delete |
| SOS alert screen | EMERGENCY SOS; Emergency situation detected; Sending alerts in...; 10; Location: Unknown; Safety Status: UNKNOWN; I'M SAFE — CANCEL; SEND SOS NOW |
| Shared journey/status strings | Journey Active; No active journey; Segment %1$d of %2$d; Safe; Caution; Unsafe; Unknown; ⚠️ Entering unsafe area; ⚡ Exercise caution; Offline mode - Using cached data; Location permission is required for safety monitoring; Analyze Route; Start Journey; Stop Journey |
| Menu and header actions | 👥 SOS Contacts; Sign Out |

### 7.2 Website text copy

| Screen / area | Visible text tags and copy |
|---|---|
| Page metadata and header | Women Safety EPS \| Premium Route Intelligence; AI-powered women's safety route analyzer using edge protection system for proactive safety monitoring.; Women Safety EPS; AI Route Intelligence; Online |
| Search panel | Plan Your Safe Route; Enter starting point...; Use my current location; Enter destination...; Find Route |
| Analysis and route controls | Analyzing route safety...; Safety Analysis; Distance; Duration; Checkpoints; Analyze Safety; Start Journey; Stop; Clear |
| Journey tracker | JOURNEY ACTIVE; CURRENT; NEXT; SAFETY; DIST; ETA; CHECKPOINTS |
| Contacts shortcut and modal | SOS Contacts; Manage SOS Emergency Contacts; Emergency Contacts; These contacts will be alerted during an SOS emergency with your live location.; Name; Phone; Email; Add Contact |
| SOS overlay | EMERGENCY SOS; Sending alerts in 10s...; Your emergency contacts will receive your live location and route details.; I'M SAFE — CANCEL; SEND SOS NOW |
| Auth modal | Women Safety EPS; Your personal safety companion; Sign In; Create Account; Username; Password; Choose a username (min 3 chars); Password (min 6 chars); Confirm password; Your data is stored securely on the server |

### 7.3 Important UI element tags and ids

| Platform | Main element tags / ids |
|---|---|
| Android | `CoordinatorLayout`, `MaterialCardView`, `TextView`, `TextInputLayout`, `MaterialAutoCompleteTextView`, `MaterialButton`, `ProgressBar`, `RecyclerView`, `FloatingActionButton`, `ImageButton`, `ScrollView`, `FrameLayout`, `cardRouteSearch`, `tvOfflineIndicator`, `tvJourneyStatus`, `btnFindRoute`, `btnAnalyzeRoute`, `btnStartJourney`, `btnStopJourney`, `btnGuestMode`, `btnTabLogin`, `btnTabRegister`, `btnLoginSubmit`, `btnRegisterSubmit`, `btnAddContact`, `btnImSafe`, `btnSendNow` |
| Website | `header`, `div`, `span`, `button`, `input`, `h1`, `h3`, `p`, `table`, `tr`, `td`, `th`, `appHeader`, `connectionStatus`, `userBadge`, `btnHeaderContacts`, `btnLogout`, `searchPanel`, `originInput`, `destinationInput`, `btnGetRoute`, `analysisProgress`, `resultsPanel`, `controlPanel`, `journeyTracker`, `btnSOS`, `contactsModal`, `sosOverlay`, `authModal`, `tabLogin`, `tabRegister`, `btnLoginSubmit`, `btnRegisterSubmit` |

## 8) Major End-User Screens And What They Do

### Android screens

- Route planner screen: lets the user enter origin and destination, find a route, and start safety analysis.
- Auth screen: lets the user sign in, create an account, or continue in demo mode.
- Route picker screen: lets the user compare route alternatives before starting travel.
- Emergency contacts screen: lets the user add, call, and delete emergency contacts.
- SOS screen: shows the countdown, location, safety status, and emergency send/cancel actions.

### Website screens

- Map and route planning screen: lets the user choose origin and destination and analyze the route.
- Results panel: shows the route safety summary and segment-level analysis.
- Journey tracker: shows the current and next segment with checkpoint progress.
- Contacts modal: manages SOS contacts in the browser.
- SOS overlay: handles the emergency send flow with a visible countdown.
- Auth modal: handles browser login and registration.

## 9) Important Repository Paths

- Android app build: [android/app/build.gradle.kts](android/app/build.gradle.kts)
- Android main activity: [android/app/src/main/java/com/womensafety/eps/ui/MainActivity.kt](android/app/src/main/java/com/womensafety/eps/ui/MainActivity.kt)
- Android strings: [android/app/src/main/res/values/strings.xml](android/app/src/main/res/values/strings.xml)
- Android auth dialog: [android/app/src/main/res/layout/dialog_auth.xml](android/app/src/main/res/layout/dialog_auth.xml)
- Android route picker: [android/app/src/main/res/layout/dialog_route_picker.xml](android/app/src/main/res/layout/dialog_route_picker.xml)
- Android contacts layout: [android/app/src/main/res/layout/activity_emergency_contacts.xml](android/app/src/main/res/layout/activity_emergency_contacts.xml)
- Android SOS layout: [android/app/src/main/res/layout/activity_sos_alert.xml](android/app/src/main/res/layout/activity_sos_alert.xml)
- Website entry point: [website/index.html](website/index.html)
- Website server: [website/server.py](website/server.py)
- Website JavaScript: [website/app.js](website/app.js), [website/auth.js](website/auth.js), [website/sos.js](website/sos.js)
- Website styles: [website/styles.css](website/styles.css)
- Kotlin backend build: [kotlin-backend/build.gradle.kts](kotlin-backend/build.gradle.kts)
- Kotlin backend entry point: [kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/Application.kt](kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/Application.kt)
- Kotlin backend database: [kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/DatabaseManager.kt](kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/DatabaseManager.kt)
- Legacy Python requirements: [backend/requirements.txt](backend/requirements.txt)

## 10) Summary Of How The Project Works

The project is a women safety system with two active user-facing experiences:

- The Android app provides the mobile-first safety workflow and can operate in standalone mode.
- The website provides the browser-based workflow with its own server and browser-side fallback behavior.

The Kotlin backend supports the Kotlin app and container deployment with auth, contacts, route analysis, search, geodata, and SOS email support. The legacy Python backend remains in the tree only as archived reference code.

The practical end-to-end story is:

- A user signs in or uses demo mode.
- The user plans a route.
- The system estimates route safety and shows segment-level guidance.
- The user starts a journey and watches the safety tracker.
- The user can trigger SOS if needed, and emergency contacts receive the alert flow.

That is the current project model described by this repository.

## 11) Android App Deep Dive

### 11.1 Build And Packaging

- Package name and namespace: `com.womensafety.eps`
- Android application id: `com.womensafety.eps`
- Compile SDK: `34`
- Target SDK: `34`
- Minimum SDK: `24`
- App version code: `1`
- App version name: `1.0`
- Kotlin Android plugin: `1.9.22`
- Android Gradle Plugin: `8.2.0`
- Gradle wrapper: `8.12`
- Compose compiler extension: `1.5.8`
- Jetpack Compose BOM: `2024.02.02`
- Core app build features enabled: `viewBinding`, `dataBinding`, `compose`, `buildConfig`
- Runtime mode default: standalone local-first mode
- BuildConfig fields used by the app:
    - `STANDALONE_MODE = true`
    - `CLOUD_AI_API_KEY`
    - `CLOUD_AI_MODEL`

The app is built to work as a self-contained mobile client. The backend is optional for some flows, but the app keeps local functionality even when server calls are unavailable.

### 11.2 Main Android Screens

- Main map and route planner screen
    - The screen shows the map, origin search, destination search, route analysis controls, offline indicator, and journey controls.
- Authentication dialog
    - This dialog handles sign in, create account, and demo mode entry.
- Route picker dialog
    - This dialog compares primary and alternative route options before the user begins a journey.
- Emergency contacts screen
    - This screen lists trusted contacts, supports calling and deletion, and shows the empty state when no contacts exist.
- Add contact dialog
    - This dialog collects name, phone, email, and relationship details for SOS alerts.
- SOS alert screen
    - This screen shows the emergency countdown, current location, current safety status, and the cancel/send actions.

### 11.3 Android Runtime State

The main activity keeps a fairly large runtime state because the screen combines routing, mapping, auth, and safety monitoring in one place.

- `authRepository`
    - Handles auth persistence and server communication.
- `isGuestMode`
    - Marks demo access without a full account session.
- `segmentPolylines`
    - Stores route segment overlays on the map.
- `routePolyline`
    - Stores the current full route line.
- `originMarker` and `destMarker`
    - Store the visible start and destination markers.
- `originLatLng` and `destLatLng`
    - Store the selected route endpoints.
- `originPlaceName` and `destinationPlaceName`
    - Store the user-facing place labels.
- `routeAnalyzed`
    - Tracks whether a route has already been evaluated.
- `allRoutes`
    - Stores route alternatives for the route picker.
- `originSearchResults` and `destinationSearchResults`
    - Hold the current autocomplete search results.
- `originSearchJob` and `destinationSearchJob`
    - Allow debounced search cancellation.
- `suppressSearchUpdates`
    - Prevents the UI from spamming lookup calls during programmatic changes.
- `originSuggestionsAdapter` and `destinationSuggestionsAdapter`
    - Drive the dropdown suggestion lists.

This state model is important because it lets the same activity manage map rendering, auth, and route status without depending on a separate navigation stack.

### 11.4 Android Flow Details

#### Authentication flow

- On startup the app checks whether a local auth session already exists.
- If a session exists, the app attempts to fetch the current user.
- If the user is valid, the app proceeds directly into the safety screen.
- If not, the auth dialog is shown.
- The user can switch between sign in and create account tabs.
- Demo mode is available when the user wants to explore without registering.

#### Route planning flow

- The user enters a start point and destination, or uses the current location.
- Autocomplete suggestions appear as the user types.
- A route search can be executed once both endpoints are set.
- The route can then be analyzed for safety.
- If multiple route options are available, the route picker dialog allows comparison.

#### Journey flow

- Once a route is selected, the app can start journey tracking.
- The journey controls expose analyze, start, and stop actions.
- The app shows a current status string such as no active journey or journey active.
- The offline indicator appears when the app falls back to cached behavior.

#### Emergency flow

- The emergency contacts screen is used to maintain trusted responders.
- The SOS button launches the emergency overlay.
- A countdown is shown so the user can cancel if the trigger was accidental.
- When the timer expires or the user presses send now, the SOS alert logic runs.

### 11.5 Android Text Tag And Copy Inventory

#### App shell and route planner

- `Safety route planner`
- `Plan a safer trip, compare routes, and start tracking from one screen.`
- `Start point`
- `Destination`
- `Find Route`
- `OFFLINE MODE`
- `No active journey`
- `Analyze`
- `Start`
- `Stop`

#### Authentication dialog

- `Women Safety EPS`
- `Secure sign-in or continue in demo mode`
- `Sign In`
- `Create Account`
- `Username`
- `Password`
- `Choose a username (min 3 chars)`
- `Area / city (optional)`
- `Password (min 6 chars)`
- `Confirm password`
- `No account? Explore the full UI in demo mode.`
- `Continue as Demo`
- `🔒 Your data is stored securely on the server`

#### Route picker dialog

- `Choose the safest route`
- `Compare distance and travel time before you start.`
- `Route A (Primary)`
- `Route B (Alternative)`
- `Back to map`

#### Emergency contacts screen

- `Emergency Contacts`
- `No emergency contacts added yet.`
- `Tap + to add your first contact.`
- `Add Emergency Contact`
- `Name`
- `Phone Number`
- `Email (optional)`
- `Relationship (e.g., Father, Friend)`
- `Add Contact`
- `Cancel`

#### Contact card labels

- `Contact Name`
- `Relationship`
- `+91 1234567890`
- `email@example.com`
- `Call`
- `Delete`

#### SOS alert screen

- `EMERGENCY SOS`
- `Emergency situation detected`
- `Sending alerts in...`
- `10`
- `Location: Unknown`
- `Safety Status: UNKNOWN`
- `✅ I'M SAFE — CANCEL`
- `🚨 SEND SOS NOW`

#### Shared status strings and alerts

- `Journey Active`
- `No active journey`
- `Segment %1$d of %2$d`
- `Safe`
- `Caution`
- `Unsafe`
- `Unknown`
- `⚠️ Entering unsafe area`
- `⚡ Exercise caution`
- `Offline mode - Using cached data`
- `Location permission is required for safety monitoring`
- `Analyze Route`
- `Start Journey`
- `Stop Journey`

#### Menu and header actions

- `👥 SOS Contacts`
- `Sign Out`

#### Additional Android runtime messages seen in code

- `Demo mode active. You can explore the UI with local data.`
- `Please enter username and password`
- `Signing in...`
- `Login failed`
- `Username must be at least 3 characters`
- `Password must be at least 6 characters`
- `Passwords do not match`
- `Creating account...`
- `Registration failed`
- `Location permission required for safety monitoring`

### 11.6 Android Client Responsibilities

- The activity handles map setup and marker management.
- The activity handles auth entry and logout.
- The activity handles route search and route selection.
- The activity handles journey lifecycle actions.
- The activity handles emergency contact entry points.
- The activity surfaces offline and permission states.

### 11.7 Android Client Data Sources

- The app uses `ApiClient` to reach local backend services on port `8000`.
- Emulator detection switches the local host from `127.0.0.1` to `10.0.2.2`.
- The app also uses external geocoding and routing APIs.
- Local caching is used for offline resilience.

## 12) Website Deep Dive

### 12.1 HTML And Visual Structure

The website is built as a single-page browser interface with a map-first layout.

- `#map`
    - The full-page map canvas.
- `.ui-layer`
    - The overlay that holds panels and floating controls.
- `#appHeader`
    - The top header with title, status, contacts, and sign-out actions.
- `#searchPanel`
    - The route search panel.
- `#analysisProgress`
    - The analysis status card.
- `#resultsPanel`
    - The route safety results panel.
- `#controlPanel`
    - The bottom route information and journey controls.
- `#alertToast`
    - The alert toast for transient safety messages.
- `#journeyTracker`
    - The floating journey telemetry HUD.
- `#btnSOS`
    - The floating SOS button.
- `#contactsModal`
    - The emergency contacts modal.
- `#sosOverlay`
    - The fullscreen SOS alert overlay.
- `#authModal`
    - The sign-in and registration modal.

### 12.2 Website Styling And Theme

- Typography uses `Outfit` for headings and `Inter` for body text.
- The page uses a dark glassmorphism look with translucent panels.
- Colors lean toward deep navy, violet accents, rose accents, and safety colors for safe/caution/unsafe states.
- The map is styled as the visual background rather than as a simple embedded widget.
- Multiple overlay layers are used so the experience feels like a control center instead of a plain form.

### 12.3 JavaScript Module Responsibilities

#### app.js

- Owns the core map and route workflow.
- Manages the state object for route coordinates, segments, markers, journey telemetry, and analysis results.
- Sets up Leaflet, OpenStreetMap tiles, and event handlers.
- Implements geocode autocomplete for origin and destination inputs.
- Handles route search, analysis, journey progress, and alert display.

Important state fields in `app.js`:

- `map`
- `routeLayer`
- `segmentLayers`
- `segmentMarkers`
- `markers`
- `originLatLng`
- `destinationLatLng`
- `originName`
- `destinationName`
- `routeCoordinates`
- `segments`
- `analysisResults`
- `journeyActive`
- `currentSegmentIndex`
- `autocompleteTimers`
- `activeDropdown`
- `gpsWatchId`
- `liveMarker`
- `lastGpsPosition`
- `lastGpsTime`
- `confirmedCheckpoints`
- `gpsLostTimer`
- `journeyStartTime`
- `offlineSince`
- `tripDistanceKm`
- `avgPaceMinKm`
- `_paceReadings`

#### auth.js

- Owns browser authentication.
- Stores the auth token in `localStorage` under `eps_auth_token`.
- Calls the browser API for sign in, registration, logout, and `me` lookup.
- Shows and hides the auth modal.
- Updates the user badge after login.
- Reloads SOS contacts after auth changes.

#### sos.js

- Owns emergency contact management.
- Uses the logged-in server API when possible.
- Falls back to `localStorage` when the user is not authenticated.
- Manages the SOS countdown, overlay, and alert send flow.
- Builds the emergency contact cards and button actions.
- Sends emergency data using location, journey, and safety context.

#### sw.js

- Provides service worker support for offline use.
- Helps keep the browser app usable when network conditions are weak.

### 12.4 Website Text Tag And Runtime Message Inventory

#### Page metadata and header

- `Women Safety EPS | Premium Route Intelligence`
- `AI-powered women's safety route analyzer using edge protection system for proactive safety monitoring.`
- `Women Safety EPS`
- `AI Route Intelligence`
- `Online`

#### Search and route panel

- `Plan Your Safe Route`
- `Enter starting point...`
- `Use my current location`
- `Enter destination...`
- `Find Route`

#### Results and journey control text

- `Analyzing route safety...`
- `Safety Analysis`
- `Distance`
- `Duration`
- `Checkpoints`
- `Analyze Safety`
- `Start Journey`
- `Stop`
- `Clear`
- `JOURNEY ACTIVE`
- `CURRENT`
- `NEXT`
- `SAFETY`
- `DIST`
- `ETA`
- `CHECKPOINTS`

#### Contacts modal and status text

- `SOS Contacts`
- `Manage SOS Emergency Contacts`
- `Emergency Contacts`
- `These contacts will be alerted during an SOS emergency with your live location.`
- `Name`
- `Phone`
- `Email`
- `Add Contact`

#### SOS overlay text

- `EMERGENCY SOS`
- `Sending alerts in 10s...`
- `Your emergency contacts will receive your live location and route details.`
- `I'M SAFE — CANCEL`
- `SEND SOS NOW`

#### Auth modal text

- `Women Safety EPS`
- `Your personal safety companion`
- `Sign In`
- `Create Account`
- `Username`
- `Password`
- `Choose a username (min 3 chars)`
- `Password (min 6 chars)`
- `Confirm password`
- `Your data is stored securely on the server`

#### Website runtime alerts from app.js

- `❌ GPS Not Available`
- `Your browser does not support geolocation.`
- `📍 Location Found`
- `Your current location has been set as the starting point.`
- `❌ Location Error`
- `Could not get your location. Check GPS permissions.`
- `⚠️ Missing Locations`
- `Type a place name or click on the map to set start and end points.`
- `🗺️ Finding Routes`
- `Calculating routes including alternatives...`
- `❌ Route Error`
- `Failed to find route.`
- `⚠️ No Route`
- `Find a route first before analyzing.`
- `⚠️ No Segments`
- `Route has no segments. Try finding the route again.`
- `❌ Analysis Failed`
- `❌ GPS Required`
- `Your browser does not support GPS. Journey tracking requires location access.`
- `🛡️ Journey Started`
- `GPS tracking is active. You will receive safety alerts as you travel.`
- `🚨 Entering UNSAFE Area`
- `Exercise extreme caution. Press SOS if you feel threatened.`
- `✅ Journey Complete!`
- `You have safely reached your destination! All checkpoints confirmed.`
- `🚨 Checkpoint ...`
- `⚡ Checkpoint ...`
- `✅ Checkpoint ...`
- `GPS Signal Lost`
- `Cannot detect your position. Are you safe?`
- `✅ Analysis complete!`
- `❌ GPS Error`
- `No results found`

#### Website runtime messages from auth.js

- `Please enter username and password.`
- `Signing in...`
- `Sign In`
- `Please fill all fields.`
- `Passwords do not match.`
- `Creating account...`
- `Create Account`

#### Website runtime messages from sos.js

- `No emergency contacts added yet.`
- `Could not save contact`
- `No emergency contacts! Add contacts first.`
- `📡 Gathering location & nearby info...`
- `📧 Sending SOS emails...`
- `⚠️ Email failed — trying WhatsApp fallback...`

### 12.5 Website Endpoint Map

The browser client talks to the local server-side API and proxy routes.

- `/api/auth/register`
    - Registers a user and returns a token.
- `/api/auth/login`
    - Signs a user in and returns a token.
- `/api/auth/logout`
    - Clears the current session token.
- `/api/auth/me`
    - Returns the current authenticated user.
- `/api/contacts`
    - Lists contacts or creates a new contact.
- `/api/contacts/{id}`
    - Deletes a contact.
- `/api/sos/email`
    - Sends emergency email alerts.
- `/api/search`
    - Returns web search results.
- `/api/analyze`
    - Returns route safety analysis.
- `/api/geocode`
    - Returns geocode/autocomplete results.
- `/api/reverse-geocode`
    - Returns address details for a coordinate.
- `/api/places`
    - Returns nearby places around a coordinate.
- `/api/places-bulk`
    - Handles multiple coordinate lookups in one call.
- `/ors/*`
    - Proxies OpenRouteService routing and geocoding traffic.

### 12.6 Website Storage And Offline Behavior

- `eps_auth_token`
    - Stores the browser auth token.
- `sos_contacts`
    - Stores emergency contacts for fallback use.
- Service worker registration happens on page load.
- If server auth is unavailable, the website still uses fallback contact storage.
- If a user is logged out, the contacts modal still renders the local state.

### 12.7 Website User Journey Responsibilities

- The website shows the route as an overlay on the map.
- The website lets the user select origin and destination by typing or map interaction.
- The website can escalate to journey tracking after route analysis.
- The website can alert the user visually when danger is detected.
- The website gives the user a fast SOS path without leaving the page.

## 13) Kotlin Backend Deep Dive

### 13.1 Boot Sequence

- `main()` starts a Ktor embedded Netty server.
- `Application.module()` initializes the database and installs server plugins.
- `DatabaseManager.initialize()` creates the SQLite schema when needed.
- `DefaultHeaders`, `Compression`, `CORS`, `ContentNegotiation`, and `StatusPages` are installed early.
- Routing is then configured for health, analysis, auth, contacts, search, geodata, SOS, and proxy behavior.
- If `WEBSITE_DIR` is present, the backend also serves website static files.

### 13.2 Environment And Configuration Model

The backend reads runtime configuration from environment variables.

- `APP_NAME`
- `PORT`
- `API_VERSION`
- `CACHE_EXPIRY_HOURS`
- `MAX_SEARCH_RESULTS`
- `SQLITE_PATH`
- `DATABASE_URL`
- `WEBSITE_DIR`
- `NVIDIA_API_KEY`
- `NVIDIA_BASE_URL`
- `NVIDIA_ANALYSIS_MODEL`
- `NVIDIA_WEB_MODEL`
- `ORS_BASE_URL`
- `ORS_API_KEY`
- `MAILJET_API_KEY`
- `MAILJET_SECRET_KEY`
- `MAILJET_FROM_EMAIL`
- `MAILJET_FROM_NAME`
- `USER_AGENT`
- `ALLOWED_ORIGINS`

Important runtime defaults:

- Port defaults to `8000`.
- API version defaults to `v1`.
- SQLite falls back to `women_safety.db` if no path is configured.
- Allowed origins default to `*` for development convenience.

### 13.3 Data Model Catalog

The Kotlin backend uses typed request and response models for the entire API surface.

- `AuthRequest`
    - Username and password payload for sign in or registration.
- `AuthResponse`
    - Token and username returned after auth success.
- `UserInfo`
    - Current authenticated user details.
- `ContactDto`
    - Stored contact record returned by the API.
- `ContactRequest`
    - Contact creation payload.
- `SafetyStatus`
    - `SAFE`, `CAUTION`, `UNSAFE`, `UNKNOWN`.
- `SegmentData`
    - Route segment input with geometry and order.
- `RouteAnalysisRequest`
    - Route analysis payload made of segment data.
- `CachedAnalysisRequest`
    - Request for cached decisions by segment ids.
- `LocalSummarySubmission`
    - Locally observed safety summary input.
- `HomeFeedRequest`
    - Area and user context for feed generation.
- `HomeFeedItem`
    - Single card in a feed rail.
- `HomeFeedSection`
    - Group of feed items.
- `HomeFeedFeatured`
    - Featured card at the top of the feed.
- `HomeFeedResponse`
    - Full feed response.
- `GeocodeResult`
    - Search result for address lookup.
- `ReverseGeocodeResult`
    - Road and locality details for a coordinate.
- `SearchResult`
    - Generic search record.
- `SearchResponse`
    - Search response list wrapper.
- `WebData`
    - Source bundle used for analysis.
- `SegmentResult`
    - Safety verdict for a route segment.
- `RouteAnalysisResponse`
    - Whole route analysis response.
- `ScrapeRouteResponse`
    - Raw scraped source bundle per segment.
- `AnalyzeRequest`
    - Generic web route analysis input.
- `PlacesBulkRequest`
    - Multiple coordinate batch request.
- `BulkPoiMetrics`
    - Aggregated POI counters.
- `PoiEntry`
    - Nearby place entry with optional contact data.
- `NearbyPoisResponse`
    - Nearby POI categories.
- `SosEmailRequest`
    - Emergency email payload.
- `EmailError`
    - Per-recipient delivery failure.
- `SosEmailResponse`
    - Email delivery result summary.
- `HealthResponse`
    - Service health response.
- `CachedDecisionRow`
    - SQLite row projection for cached safety decisions.

### 13.4 SQLite Schema

#### users

- `id`
- `username`
- `password_hash`
- `created_at`

Purpose:

- Stores registered accounts.
- Uses a unique username constraint.

#### contacts

- `id`
- `user_id`
- `name`
- `phone`
- `email`
- `created_at`

Purpose:

- Stores emergency contacts per user.
- Uses a foreign key to `users`.
- Supports deletion with cascade semantics.

#### sessions

- `token`
- `user_id`
- `expires_at`

Purpose:

- Stores bearer sessions.
- Supports 30-day auth persistence.

#### summaries

- `summary_id`
- `segment_id`
- `report_id`
- `raw_content`
- `summary_text`
- `keywords`
- `crime_types`
- `severity_hint`
- `model_used`
- `created_at`

Purpose:

- Stores text summaries used later for safety reasoning.

#### safety_decisions

- `decision_id`
- `segment_id`
- `route_id`
- `safety_status`
- `confidence`
- `explanation`
- `keywords`
- `crime_types`
- `sources_count`
- `model_used`
- `reasoning_content`
- `created_at`
- `expires_at`

Purpose:

- Stores route safety outputs and their expiry window.
- Supports cached segment-level analysis.

#### indexes

- `idx_sessions_expires_at`
- `idx_safety_decisions_segment_id`
- `idx_safety_decisions_expires_at`
- `idx_contacts_user_id`

Purpose:

- Keeps session lookup and decision lookup fast.

### 13.5 API Route Catalog

#### Health and status

- `GET /health`
    - Simple service liveness check.
- `GET /api/v1/health`
    - Structured health response with database and AI availability.

#### Analysis and feed

- `POST /api/v1/home-feed`
    - Builds an area-specific bulletin.
- `POST /api/v1/analyze-route`
    - Analyzes a multi-segment route.
- `POST /api/v1/scrape-route`
    - Returns the source bundle per segment.
- `POST /api/v1/get-cached-analysis`
    - Returns cached segment verdicts.
- `POST /api/v1/submit-local-summary`
    - Accepts a local observation summary and turns it into a segment result.

#### Auth and contacts

- `POST /api/auth/register`
    - Creates a user and a session token.
- `POST /api/auth/login`
    - Logs in an existing user.
- `POST /api/auth/logout`
    - Deletes the active session token.
- `GET /api/auth/me`
    - Returns the current user.
- `GET /api/contacts`
    - Returns the current user's emergency contacts.
- `POST /api/contacts`
    - Creates a contact.
- `DELETE /api/contacts/{id}`
    - Deletes a contact.

#### Search and geodata

- `GET /api/search`
    - Performs a multi-source web search.
- `GET /api/geocode`
    - Returns geocode/autocomplete candidates.
- `GET /api/reverse-geocode`
    - Returns human-readable location data for coordinates.
- `GET /api/places`
    - Returns nearby places around a coordinate.
- `POST /api/places-bulk`
    - Returns batch POI lookups.
- `POST /api/analyze`
    - Analyzes arbitrary web route input.

#### External routing proxy

- `GET /api/ors`
- `POST /api/ors`
- `GET /api/ors/{...}`
- `POST /api/ors/{...}`

Purpose:

- Proxies OpenRouteService traffic without exposing the browser to CORS or key handling issues.

#### SOS

- `POST /api/sos/email`
    - Sends emergency email alerts.

### 13.6 Service Responsibilities

#### AnalysisService

- Builds home-feed style area bulletins.
- Collects source material from web search and geodata services.
- Analyzes full routes one segment at a time.
- Scrapes source data for each segment when requested.
- Serves cached analysis results when they already exist.
- Accepts local summary submissions and turns them into structured decisions.

#### GeoSearchService

- Performs place geocoding.
- Performs reverse geocoding.
- Aggregates search results from DuckDuckGo, Wikipedia, Google News RSS, and Bing News RSS.
- Queries nearby POIs from Overpass.
- Maintains a local search cache for repeated queries.

#### SosEmailService

- Builds emergency email content.
- Sends alerts using Mailjet.
- Uses the SOS payload that contains location, contacts, safety status, and trip context.

#### HttpSupport

- Performs outbound HTTP requests with a shared client.
- Parses XML safely.
- Strips HTML from snippets.
- Joins non-blank strings.
- Encodes URL values.
- Normalizes user agent values.

### 13.7 Caching And Fallback Behavior

- Route safety decisions are cached in SQLite and reused until expiry.
- Search results are cached in memory for repeated queries.
- Home feed items are deduplicated across sources.
- When the model response is unavailable, fallback decisions are generated.
- When the source bundle is incomplete, the code still returns a usable safety result.

### 13.8 Error Handling And Observability

- `StatusPages` converts auth and validation exceptions into JSON responses.
- Unhandled failures are logged with the server logger.
- The backend returns `401` for auth problems, `409` for duplicate usernames, `400` for invalid payloads, and `500` for unexpected failures.
- The health endpoint reports whether the database is reachable and whether the AI key is configured.

### 13.9 External Data Sources Used By The Backend

- OpenStreetMap Nominatim for geocoding.
- Photon reverse geocoding.
- DuckDuckGo Lite for search.
- Wikipedia search API.
- Google News RSS.
- Bing News RSS.
- Overpass API for nearby places.
- NVIDIA hosted model endpoints for reasoning.
- Mailjet for emergency email delivery.

## 14) Legacy Python Backend Deep Dive

### 14.1 Dependency Matrix

The archived Python backend depends on the following stack:

- `fastapi==0.135.3`
- `uvicorn[standard]==0.42.0`
- `sqlalchemy==2.0.48`
- `psycopg2-binary==2.9.11`
- `alembic==1.18.4`
- `pydantic==2.12.5`
- `pydantic-settings==2.13.1`
- `python-dotenv==1.2.2`
- `duckduckgo-search==8.1.1`
- `beautifulsoup4==4.14.3`
- `newspaper3k==0.2.8`
- `lxml==6.0.2`
- `requests==2.33.1`
- `openai==2.30.0`
- `faiss-cpu==1.13.2`
- `sentence-transformers==5.3.0`
- `python-multipart==0.0.22`
- `httpx==0.28.1`

### 14.2 Original Role In The Repo

- The Python backend was the original server-side implementation.
- It handled the earlier FastAPI-based API surface.
- It paired with the browser app before the Kotlin backend migration.
- It is now retained as reference material rather than the active path.

### 14.3 Historical Responsibilities

- Auth and session management.
- Emergency contacts.
- Search and geocoding.
- Route analysis support.
- Web scraping and AI integration.
- Website serving and browser flow support.

### 14.4 Why It Remains In The Tree

- It provides historical context for the Kotlin reimplementation.
- It gives a readable reference for the old API shape.
- It helps compare legacy and current behavior.
- It should not be treated as the live Kotlin backend.

## 15) End-To-End Scenario Guides

### 15.1 First-Time Android User

1. The user opens the app.
2. The auth dialog appears.
3. The user chooses sign in, create account, or demo mode.
4. The map and route planner become available.
5. The user enters a start point and destination.
6. The app resolves the places and shows the route.
7. The user reviews route alternatives if offered.
8. The user starts the journey.
9. The journey tracker begins showing checkpoints and safety state.
10. The user can open emergency contacts or SOS at any time.

### 15.2 Returning Authenticated Android User

1. The app opens and checks local session state.
2. If the session is valid, the user badge appears.
3. Contacts are reloaded.
4. The route planner is ready immediately.
5. The user continues with route planning and journey tracking.

### 15.3 Website User Flow

1. The browser loads the web app.
2. The auth modal appears when needed.
3. The user signs in or registers.
4. The route search panel accepts origin and destination.
5. The route is fetched and analyzed.
6. The results panel shows the safety verdict.
7. The journey tracker shows current progress.
8. The contacts modal and SOS overlay remain reachable.

### 15.4 Emergency During Travel

1. The user receives an unsafe segment warning.
2. The UI shows a visible unsafe alert.
3. The user can acknowledge or trigger SOS.
4. If the countdown is allowed to finish, contacts are alerted.
5. If the user is safe, the cancel action closes the overlay.

### 15.5 Offline Or Partial Connectivity

1. The app or website falls back to cached behavior.
2. The Android app can keep local-first state alive.
3. The website can still render localStorage contacts.
4. The service worker supports browser resilience.
5. The user sees offline or fallback cues where relevant.

### 15.6 Backend Unavailable

1. The Android app stays usable in standalone mode.
2. The website still works as a browser app if its own server is running.
3. The Kotlin backend can be reintroduced when server-backed flows are needed.
4. The legacy Python backend is not part of the active dependency path.

## 16) Deployment And Local Run Matrix

### 16.1 Android

- Run from `android/`.
- Build command: `.\gradlew.bat assembleDebug` on Windows PowerShell, or the equivalent wrapper command in the Android folder.
- The app should be tested on either a device or emulator with a valid Google Maps key and any optional cloud keys configured in local properties.

### 16.2 Website

- Run from `website/`.
- Command: `python server.py`
- Default port: `3000`
- The browser app can then be opened in the local browser at `http://localhost:3000`.

### 16.3 Kotlin Backend

- Run from `kotlin-backend/`.
- Build command: `gradle build`
- Run command: `gradle run`
- Default port: `8000`

### 16.4 Docker

- The compose file starts the Kotlin backend service.
- Port mapping exposes backend `8000:8000`.
- The website folder is mounted into the container when static hosting is desired.
- The container environment supplies backend keys and database path settings.

### 16.5 Emulator And Device Connectivity

- Emulator traffic uses `10.0.2.2` for local host access.
- Physical device traffic uses the loopback host only if the server is reachable from the device context.
- The Android client switches host selection automatically in `ApiClient`.

## 17) Security And Privacy Notes

- Passwords are hashed with PBKDF2 using SHA-256 in the Kotlin backend.
- Session tokens are stored with expiry semantics.
- The backend uses bearer auth for protected endpoints.
- SQLite foreign keys are enabled in the backend database connections.
- The website uses localStorage as fallback for auth and contacts, so browser state is local to the device.
- CORS is permissive in development and should be tightened for production deployment.
- SOS payloads include only the emergency context required to notify trusted contacts.
- Current development configuration values should be externalized for production use.

## 18) Troubleshooting Guide

### 18.1 Android map does not load

- Check the Google Maps key in the Android resources and local configuration.
- Confirm the device has network access.
- Confirm the map fragment is initialized and location permissions are granted if needed.

### 18.2 Android cannot reach the backend

- On an emulator, the host should resolve through `10.0.2.2`.
- On a device, confirm the backend is reachable from the device network.
- Verify the backend is running on port `8000`.

### 18.3 Website auth modal keeps returning

- Confirm `website/server.py` is running.
- Confirm the browser can reach `/api/auth/me`.
- Remove stale localStorage auth tokens if needed.

### 18.4 Route search returns no results

- Confirm geocoding services are reachable.
- Make sure the origin and destination are set.
- Check browser or server network errors for the geocode proxy.

### 18.5 SOS cannot send

- Add at least one emergency contact with a phone or email.
- Confirm the backend email settings are configured.
- Check the browser console or backend logs for delivery failures.

### 18.6 SQLite or session errors

- Confirm the configured SQLite directory exists.
- Check write permissions for the database path.
- Ensure the same database path is used consistently across restart cycles.

## 19) Glossary

- EPS: Edge Protection System.
- Standalone mode: the Android app can work without requiring a live backend for basic use.
- Demo mode: an auth-free exploration mode in the Android app.
- Segment: one routed piece of a journey used for safety evaluation.
- Checkpoint: a progress marker during an active journey.
- Safety status: the classification returned by analysis, usually safe, caution, unsafe, or unknown.
- Home feed: the area-specific bulletin generated by the backend.
- Cached decision: a previously computed segment verdict stored for later reuse.
- Local summary: a summary of local observations used to build a segment result.
- SOS: emergency alert flow for trusted contacts.
- Fallback: a local or alternate path used when the primary service is unavailable.

## 20) File-Level Summary

### Android files

- `android/app/build.gradle.kts`
    - App build configuration, Compose setup, and runtime constants.
- `android/app/src/main/java/com/womensafety/eps/ui/MainActivity.kt`
    - Main map, auth, and journey activity.
- `android/app/src/main/java/com/womensafety/eps/data/remote/ApiClient.kt`
    - Retrofit host and service wiring.
- `android/app/src/main/res/layout/activity_main.xml`
    - Main map and route planner layout.
- `android/app/src/main/res/layout/dialog_auth.xml`
    - Auth dialog layout.
- `android/app/src/main/res/layout/dialog_route_picker.xml`
    - Route comparison dialog layout.
- `android/app/src/main/res/layout/activity_emergency_contacts.xml`
    - Emergency contacts screen layout.
- `android/app/src/main/res/layout/activity_sos_alert.xml`
    - SOS emergency screen layout.
- `android/app/src/main/res/values/strings.xml`
    - Shared app strings and safety labels.
- `android/app/src/main/res/menu/main_menu.xml`
    - Contacts and sign-out menu items.

### Website files

- `website/index.html`
    - Browser UI shell and all overlay containers.
- `website/styles.css`
    - Theme, typography, panels, and responsive styling.
- `website/app.js`
    - Map logic, routing, analysis, journey tracking, and alerts.
- `website/auth.js`
    - Browser auth flow.
- `website/sos.js`
    - Emergency contacts and SOS flow.
- `website/sw.js`
    - Offline support.
- `website/server.py`
    - Local website server and API proxy.

### Kotlin backend files

- `kotlin-backend/build.gradle.kts`
    - Ktor and JVM build configuration.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/Application.kt`
    - Server entry point and route wiring.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/AppConfig.kt`
    - Environment configuration.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/ApiModels.kt`
    - Request and response data classes.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/DatabaseManager.kt`
    - SQLite persistence and session logic.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/JsonSupport.kt`
    - Jackson configuration.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/service/AnalysisService.kt`
    - Route analysis and home feed generation.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/service/GeoSearchService.kt`
    - Search and geodata integrations.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/service/SosEmailService.kt`
    - SOS email delivery.
- `kotlin-backend/src/main/kotlin/com/womensafety/eps/backend/support/HttpSupport.kt`
    - Shared outbound HTTP helpers.

### Legacy Python files

- `backend/requirements.txt`
    - Archived Python dependency list.
- `backend/app/main.py`
    - Legacy FastAPI entry point.
- `backend/app/api/v1/routes.py`
    - Legacy route module.

## 21) Final Operating Summary

The repository now represents one project with three active user-facing surfaces and one archived backend implementation:

- Android Kotlin app for mobile usage.
- Browser website for web usage.
- Kotlin backend for the current server-side runtime.
- Legacy Python backend for reference only.

The end-to-end behavior is straightforward:

- A user authenticates or uses demo mode.
- A route is selected.
- The route is analyzed for safety.
- The journey is tracked with live checkpoints.
- Emergency contacts are ready to receive an SOS if needed.

This is the current full product model documented by the repository.
