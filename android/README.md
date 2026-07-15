# Women Safety EPS Android Application

An advanced women's safety application using Edge Protection System (EPS) with continuous route monitoring.

## Features

### 🗺️ Map-Based Route Monitoring
- Real-time location tracking using Google Maps
- Visual safety indicators on route segments
- Automatic segment progression tracking

### 🤖 Local-First Safety Engine
- **On-device analysis**: Kotlin safety scoring and local summarization
- **Optional model file**: A sideloaded GGUF model can enrich summaries
- No localhost, website, or backend service is required for the Android flow

### 🔒 Offline Support
- Cached safety data stored locally in Room database
- Distance-based estimation when offline
- Proactive guidance even without internet

### ⚡ Real-Time Alerts
- Color-coded safety indicators (Safe/Caution/Unsafe)
- Proactive warnings before entering risky areas
- Foreground service for continuous tracking

## Architecture

```
app/
├── data/
│   ├── local/          # Room database, DAOs
│   ├── remote/         # API services
│   └── model/          # Data models
├── repository/         # Data layer
├── service/            # Location & tracking services
├── ui/                 # Activities & ViewModels
└── WomenSafetyApplication.kt
```

## Setup Instructions

### Prerequisites
1. Android Studio Hedgehog or newer
2. Android SDK 24+
3. Google Maps API Key

### Configuration

1. **Get Google Maps API Key**
   - Go to [Google Cloud Console](https://console.cloud.google.com/)
   - Enable Maps SDK for Android
   - Create API Key
   - Add to `local.properties`:
     ```
     MAPS_API_KEY=your_api_key_here
     ```

2. **Optional OpenRouteService API Key**
   - Add this to `local.properties` for live route alternatives:
     ```
     ORS_API_KEY=your_openrouteservice_key_here
     ```
   - If this key is missing, the app still runs and uses a local route preview.

3. **Build & Run**
   ```bash
   ./gradlew assembleDebug
   ```

## Key Technologies

- **Kotlin** - Modern Android development
- **Google Maps SDK** - Map visualization
- **Room Database** - Local caching
- **Retrofit** - API communication
- **Coroutines & Flow** - Async operations
- **ViewModel & LiveData** - MVVM architecture

## Usage

1. **Grant Permissions**: Allow location access when prompted
2. **Analyze Route**: Click "Analyze" to assess route safety
3. **Start Journey**: Click "Start" to begin monitoring
4. **Monitor Progress**: Watch as you progress through segments
5. **Stop Journey**: Click "Stop" when you reach destination

## Safety Status Colors

- 🟢 **Green (Safe)**: No significant concerns
- 🟡 **Yellow (Caution)**: Exercise vigilance
- 🔴 **Red (Unsafe)**: High risk, avoid if possible
- ⚪ **Gray (Unknown)**: Not yet analyzed

## Local AI Analysis

The Android app now uses a Kotlin-only local safety analysis engine by default.

Optional GGUF model files can still be sideloaded into app storage, but the app does not depend on a native llama.cpp binding to stay functional.

Current behavior:
1. Route text is analyzed locally in Kotlin.
2. Keywords are extracted from the route or alert context.
3. A summary and safety cues are produced even when no model file exists.
4. Cloud-based analysis remains an optional fallback in the repository, not a requirement for the app to run.

## License

Educational project for college submission.
