# Women Safety EPS Android Application

An advanced women's safety application using Edge Protection System (EPS) with continuous route monitoring.

## Features

### 🗺️ Map-Based Route Monitoring
- Real-time location tracking using Google Maps
- Visual safety indicators on route segments
- Automatic segment progression tracking

### 🤖 Hybrid AI System
- **On-Device AI**: LLaMA 3.2 - 1B for local summarization (privacy-preserving)
- **Cloud AI**: DeepSeek-V3.2 for comprehensive safety reasoning
- Smart fallback to offline mode when connectivity is low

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

2. **Backend Configuration**
   - Update BASE_URL in [ApiClient.kt](android/app/src/main/java/com/womensafety/eps/data/remote/ApiClient.kt)
   - Replace with your Render backend URL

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

## Local AI Integration (TODO)

To integrate LLaMA 3.2 - 1B:
1. Use llama.cpp Android bindings
2. Download quantized model (GGUF format)
3. Store in device storage
4. Initialize in Application class

## License

Educational project for college submission.
