# Women Safety EPS (Edge Protection System)

A comprehensive women's safety application using hybrid AI architecture with continuous route monitoring through virtual checkpoints.

## 🎯 Project Overview

This is an **EPS (Edge Protection System)** based women safety application where safety is monitored throughout the journey using multiple edge checkpoints, not just at the end of a road. Unlike traditional SOS apps that react after incidents, this system **prevents danger before it happens** through:

- **Virtual Path Segments**: Software-based checkpoints on unsafe roads
- **Continuous Monitoring**: Real-time progress tracking through segments
- **Hybrid AI Architecture**: On-device (LLaMA 3.2 - 1B) + Cloud (DeepSeek-V3.2)
- **Offline-Aware**: Works even with poor connectivity using cached data
- **Proactive Alerts**: Warns users before entering risky areas

## 🏗️ System Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                    ANDROID APPLICATION                       │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐      │
│  │ Google Maps  │  │   Location   │  │  Room Cache  │      │
│  │     SDK      │  │   Service    │  │   (SQLite)   │      │
│  └──────────────┘  └──────────────┘  └──────────────┘      │
│         │                  │                  │              │
│  ┌──────────────────────────────────────────────────┐      │
│  │          LLaMA 3.2 - 1B (On-Device AI)           │      │
│  │    • Summarization  • Keywords  • Privacy        │      │
│  └──────────────────────────────────────────────────┘      │
└─────────────────────────────────────────────────────────────┘
                            │
                            ▼ HTTPS/REST API
┌─────────────────────────────────────────────────────────────┐
│                    BACKEND (FastAPI)                         │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐      │
│  │ Web Scraper  │  │  PostgreSQL  │  │  AI Service  │      │
│  │   (FREE)     │  │   Database   │  │  DeepSeek    │      │
│  │ • DuckDuckGo │  │              │  │   V3.2       │      │
│  │ • Wikipedia  │  │              │  │              │      │
│  │ • Crime Data │  │              │  │              │      │
│  └──────────────┘  └──────────────┘  └──────────────┘      │
└─────────────────────────────────────────────────────────────┘
```

## 📱 Key Features

### 1. Virtual Path Segments
- Unsafe roads divided into software checkpoints
- No physical sensors required
- Continuous safety evaluation as user moves

### 2. Hybrid AI System

**On-Device (LLaMA 3.2 - 1B)**
- Privacy-preserving local summarization
- Keyword extraction
- Low latency processing
- Works offline

**Cloud (DeepSeek-V3.2)**
- Comprehensive reasoning over all data
- Safety classification (Safe/Caution/Unsafe)
- Confidence scoring
- Detailed explanations

### 3. Free Web Data Sources
- **DuckDuckGo**: Real-time safety news
- **Wikipedia**: Area information
- **Crime Datasets**: Public crime statistics
- **100% FREE** - No paid APIs

### 4. Offline Support
- Cached safety reports (24-hour validity)
- Distance-based segment tracking
- Estimated travel time calculations
- Graceful degradation in low connectivity

## 🚀 Getting Started

### Prerequisites

**Android Development:**
- Android Studio Hedgehog or newer
- JDK 17+
- Android SDK 24+
- Google Maps API Key

**Backend Development:**
- Python 3.10+
- PostgreSQL
- NVIDIA API Key (for DeepSeek)

### Installation

#### 1. Clone Repository
```bash
cd "d:\WOMEN SAFETY"
```

#### 2. Backend Setup

```bash
cd backend

# Create virtual environment
python -m venv venv
venv\Scripts\activate  # Windows
# source venv/bin/activate  # Linux/Mac

# Install dependencies
pip install -r requirements.txt

# Setup environment
cp .env.example .env
# Edit .env with your DATABASE_URL and API keys

# Run locally
uvicorn app.main:app --reload
```

#### 3. Android Setup

```bash
cd android

# Add your Maps API key to local.properties
echo "MAPS_API_KEY=your_key_here" >> local.properties

# Update backend URL in ApiClient.kt
# (Replace placeholder with your Render URL)

# Build and run
./gradlew assembleDebug
```

## 📊 Database Schema

### PostgreSQL Tables

**road_segments**
- segment_id (PK)
- road_name, coordinates
- safety_status, confidence
- last_updated

**web_reports**
- report_id (PK)
- segment_id, source_type
- content, url, fetched_at

**summaries**
- summary_id (PK)
- segment_id, summary_text
- keywords, crime_types
- severity_hint

**safety_decisions**
- decision_id (PK)
- segment_id, safety_status
- confidence, explanation
- reasoning_content, expires_at

### SQLite (Android - Room)

Same schema cached locally for offline access.

## 🌐 Deployment

### Backend on Render (Free Tier)

1. Create account on [Render.com](https://render.com)
2. Create new **Web Service**
3. Connect GitHub repository
4. Configure:
   - Build Command: `pip install -r requirements.txt`
   - Start Command: `uvicorn app.main:app --host 0.0.0.0 --port $PORT`
5. Add environment variables:
   - `DATABASE_URL` (from Render PostgreSQL)
   - `NVIDIA_API_KEY`
6. Deploy!

### Android App

Build release APK:
```bash
cd android
./gradlew assembleRelease
```

APK location: `android/app/build/outputs/apk/release/`

## 🔐 API Endpoints

| Endpoint | Method | Description |
|----------|--------|-------------|
| `/api/v1/analyze-route` | POST | Analyze route segments |
| `/api/v1/get-cached-analysis` | POST | Get cached results |
| `/api/v1/submit-local-summary` | POST | Submit local AI summary |
| `/api/v1/health` | GET | Health check |

## 🧪 Testing

### Backend Tests
```bash
cd backend
pytest
```

### Android Tests
```bash
cd android
./gradlew test
./gradlew connectedAndroidTest
```

## 📝 Usage Flow

1. **User opens app** → Grants location permission
2. **Selects route** → App divides into virtual segments
3. **Analyzes route** → Backend fetches web data + DeepSeek analyzes
4. **Starts journey** → Continuous segment tracking begins
5. **Progresses through segments** → Real-time safety monitoring
6. **Receives alerts** → Proactive warnings for unsafe areas
7. **Completes journey** → Journey data saved

## 🎓 Educational Purpose

This project is designed as a **college-level software engineering project** demonstrating:

- Full-stack mobile development
- Cloud integration (Render, NVIDIA)
- AI/ML integration (LLaMA, DeepSeek)
- Real-world problem solving
- Free/open-source technology stack

## 🔧 Technologies Used

### Frontend (Android)
- Kotlin
- Google Maps SDK
- Room Database
- Retrofit
- Coroutines & Flow
- ViewModel & LiveData

### Backend (Python)
- FastAPI
- PostgreSQL
- SQLAlchemy
- DuckDuckGo Search
- BeautifulSoup
- OpenAI SDK (for NVIDIA API)

### AI Models
- **LLaMA 3.2 - 1B** (On-device)
- **DeepSeek-V3.2** (Cloud via NVIDIA API)

### Infrastructure
- Render (Backend hosting)
- PostgreSQL (Database)
- Google Maps (Frontend maps)

## 📄 License

Educational project for academic purposes.

## 👥 Contributors

College Project Team

## 🙏 Acknowledgments

- Google Maps for mapping services
- NVIDIA for DeepSeek API access
- DuckDuckGo for free search
- Open-source community

## 📧 Support

For questions or issues, please refer to the project documentation in each subdirectory:
- [Android README](android/README.md)
- [Backend README](backend/README.md)

---

**Built with ❤️ for Women's Safety**
#   M E D U S A - W O M E N - S A F E T Y - A P P L I C A T I O N  
 