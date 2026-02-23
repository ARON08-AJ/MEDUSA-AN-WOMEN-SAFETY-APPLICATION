# Quick Start Guide - Women Safety EPS

## 🚀 Get Started in 5 Minutes

### 1. Backend Setup (Local Development)

```bash
# Navigate to backend
cd backend

# Create virtual environment
python -m venv venv

# Activate (Windows)
venv\Scripts\activate

# Install dependencies
pip install -r requirements.txt

# Create .env file
copy .env.example .env

# Edit .env - Update DATABASE_URL for local PostgreSQL
# Or use SQLite for quick testing:
# DATABASE_URL=sqlite:///./test.db

# Run server
uvicorn app.main:app --reload
```

Backend will run at: http://localhost:8000

Test it: http://localhost:8000/health

### 2. Android Setup

```bash
# Navigate to android folder
cd android

# Add your Google Maps API Key
# Edit local.properties and add:
MAPS_API_KEY=your_actual_api_key_here

# Open in Android Studio
# File -> Open -> Select android folder

# Update Backend URL
# Edit: ApiClient.kt
# Change BASE_URL to: http://10.0.2.2:8000/ (for emulator)
# Or your computer's IP for physical device

# Sync Gradle
# Click "Sync Now" when prompted

# Run app
# Click Run button or Shift+F10
```

### 3. Common Setup Issues

**Backend: ModuleNotFoundError**
```bash
# Make sure you're in the backend directory
cd backend
# Activate virtual environment
venv\Scripts\activate  # Windows
source venv/bin/activate  # Linux/Mac
```

**Android: Maps not showing**
- Verify API key is correct in local.properties
- Enable Maps SDK in Google Cloud Console
- Wait a few minutes for API activation

**Android: Backend connection failed**
- Use `http://10.0.2.2:8000/` for Android Emulator
- Use `http://YOUR_IP:8000/` for physical device
- Check Windows Firewall allows port 8000

### 4. Test the System

1. **Start Backend**: Should show "healthy" at /health
2. **Run Android App**: Should load map
3. **Click "Analyze"**: Backend processes demo route
4. **Segments appear**: Colored lines on map (initial: gray)
5. **Click "Start"**: Journey begins tracking

### 5. Next Steps

- [ ] Customize route in MainViewModel.kt
- [ ] Add real location data
- [ ] Integrate local LLaMA model (optional)
- [ ] Deploy to Render (see DEPLOYMENT.md)
- [ ] Build release APK

## 📚 File Structure Overview

```
WOMEN SAFETY/
├── android/                    # Android app
│   ├── app/src/main/
│   │   ├── java/.../eps/
│   │   │   ├── data/          # Models, DB, API
│   │   │   ├── repository/    # Business logic
│   │   │   ├── service/       # Location service
│   │   │   └── ui/            # Activities, ViewModels
│   │   └── res/               # Resources
│   └── build.gradle.kts       # Dependencies
│
├── backend/                    # FastAPI backend
│   ├── app/
│   │   ├── api/v1/            # API routes
│   │   ├── db/                # Database models
│   │   ├── services/          # AI & Scraping
│   │   └── main.py            # App entry
│   ├── requirements.txt
│   └── .env.example
│
├── README.md                   # Full documentation
├── DEPLOYMENT.md              # Deploy guide
└── QUICKSTART.md              # This file
```

## 🎯 Key Concepts

**Virtual Segments**: Roads divided into checkpoints
**Safety Status**: SAFE (green), CAUTION (yellow), UNSAFE (red)
**Offline Mode**: Uses cached data when internet is poor
**Hybrid AI**: On-device summarization + Cloud reasoning

## 🔑 Required Credentials

1. **Google Maps API Key**
   - Get from: https://console.cloud.google.com
   - Enable: Maps SDK for Android
   - Add to: android/local.properties

2. **NVIDIA API Key** (Already provided in .env.example)
   - For DeepSeek-V3.2 access
   - Already configured

3. **PostgreSQL** (Optional for local dev)
   - Can use SQLite initially
   - PostgreSQL required for production

## 💡 Tips

- Start with backend, test /health endpoint
- Then run Android, verify map loads
- Use demo route first before real GPS
- Check logs for errors (Logcat for Android)
- Backend logs show in terminal

## 🆘 Need Help?

1. Check error messages carefully
2. Verify all environment variables
3. Ensure ports aren't blocked (8000)
4. Review README.md for detailed docs
5. Check DEPLOYMENT.md for production setup

---

**Ready to build? Start with step 1 above! 🚀**
