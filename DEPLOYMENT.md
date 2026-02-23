# Deployment Guide - Women Safety EPS

Complete deployment instructions for production.

## 🚀 Backend Deployment on Render

### Step 1: Prepare Database

1. **Create PostgreSQL Database on Render**
   - Go to Render Dashboard
   - Click "New +" → "PostgreSQL"
   - Choose Free plan
   - Note the Internal Database URL

### Step 2: Deploy Backend

1. **Create Web Service**
   ```
   - Name: women-safety-eps-backend
   - Environment: Python 3
   - Build Command: pip install -r requirements.txt
   - Start Command: uvicorn app.main:app --host 0.0.0.0 --port $PORT
   ```

2. **Environment Variables**
   ```
   DATABASE_URL = <Your PostgreSQL Internal URL>
   NVIDIA_API_KEY = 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
   NVIDIA_BASE_URL = https://integrate.api.nvidia.com/v1
   ALLOWED_ORIGINS = *
   CACHE_EXPIRY_HOURS = 24
   MAX_SEARCH_RESULTS = 10
   DEBUG = False
   ```

3. **Manual Deploy**
   - Push code to GitHub
   - Connect repository to Render
   - Click "Manual Deploy" → "Deploy latest commit"

4. **Verify Deployment**
   - Visit: `https://your-app.onrender.com/health`
   - Should return: `{"status": "healthy"}`

### Step 3: Test API

```bash
curl -X POST https://your-app.onrender.com/api/v1/analyze-route \
  -H "Content-Type: application/json" \
  -d '{
    "route_id": "test-123",
    "segments": [{
      "segment_id": "seg-1",
      "road_name": "Main Street",
      "start_lat": 28.6139,
      "start_lng": 77.2090,
      "end_lat": 28.6149,
      "end_lng": 77.2100,
      "segment_order": 0
    }]
  }'
```

## 📱 Android Deployment

### Step 1: Configure Production

1. **Update API URL**
   
   Edit `android/app/src/main/java/com/womensafety/eps/data/remote/ApiClient.kt`:
   ```kotlin
   private const val BASE_URL = "https://your-app.onrender.com/"
   ```

2. **Add Maps API Key**
   
   Edit `android/local.properties`:
   ```
   MAPS_API_KEY=your_production_maps_key
   ```

3. **Generate Signing Key**
   ```bash
   keytool -genkey -v -keystore women-safety-release.jks \
     -keyalg RSA -keysize 2048 -validity 10000 \
     -alias women-safety-key
   ```

4. **Configure Signing in build.gradle**
   ```kotlin
   android {
       signingConfigs {
           release {
               storeFile file("women-safety-release.jks")
               storePassword "your_store_password"
               keyAlias "women-safety-key"
               keyPassword "your_key_password"
           }
       }
       buildTypes {
           release {
               signingConfig signingConfigs.release
               minifyEnabled true
               proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'), 'proguard-rules.pro'
           }
       }
   }
   ```

### Step 2: Build Release APK

```bash
cd android
./gradlew assembleRelease
```

APK location: `android/app/build/outputs/apk/release/app-release.apk`

### Step 3: Test Release Build

1. Install on physical device
2. Test all features:
   - Location permissions
   - Map loading
   - Route analysis
   - Journey tracking
   - Offline mode

## 🧪 Production Testing Checklist

### Backend
- [ ] Health check endpoint responds
- [ ] Database connection works
- [ ] Route analysis returns results
- [ ] DeepSeek API calls succeed
- [ ] Web scraping functions
- [ ] Cache system works
- [ ] CORS configured correctly

### Android
- [ ] Maps display correctly
- [ ] Location tracking works
- [ ] API calls to backend succeed
- [ ] Offline mode activates properly
- [ ] Foreground service runs
- [ ] Notifications work
- [ ] All permissions granted

## 🔒 Security Considerations

### Backend
1. **Environment Variables**: Never commit `.env` to git
2. **HTTPS Only**: Render provides SSL automatically
3. **Database**: Use internal URLs for Render PostgreSQL
4. **API Keys**: Rotate periodically

### Android
1. **ProGuard**: Enable code obfuscation
2. **API Keys**: Use BuildConfig, not hardcoded
3. **Permissions**: Request only necessary permissions
4. **Network**: Use HTTPS for all API calls

## 📊 Monitoring

### Render Dashboard
- Monitor CPU/Memory usage
- Check logs for errors
- Set up health check pings
- Configure auto-deploy on push

### Android
- Use Firebase Crashlytics (optional)
- Monitor Play Console crashes
- Track ANRs (Application Not Responding)

## 💰 Cost Breakdown (Free Tier)

| Service | Plan | Cost |
|---------|------|------|
| Render Web Service | Free | $0/month |
| Render PostgreSQL | Free | $0/month |
| Google Maps SDK | Free tier | $0 (up to limits) |
| NVIDIA DeepSeek API | Subscribed | $0 (as per your account) |
| DuckDuckGo | Free | $0 |
| Wikipedia | Free | $0 |

**Total: $0/month** (within free tier limits)

## 🔄 CI/CD Setup (Optional)

### GitHub Actions

Create `.github/workflows/deploy.yml`:

```yaml
name: Deploy Backend

on:
  push:
    branches: [ main ]

jobs:
  deploy:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v2
      - name: Deploy to Render
        uses: bounceapp/render-action@0.6.0
        with:
          render-token: ${{ secrets.RENDER_TOKEN }}
          service-id: ${{ secrets.RENDER_SERVICE_ID }}
```

## 📈 Scaling Considerations

### When to Upgrade from Free Tier

**Backend (Render)**
- Free tier: 750 hours/month, sleeps after inactivity
- Upgrade when: Consistent 24/7 usage needed
- Paid tier: $7/month for always-on

**Database (PostgreSQL)**
- Free tier: 1GB storage, 97 hours/month
- Upgrade when: Data exceeds 1GB
- Paid tier: $7/month for 10GB

**Maps API**
- Free tier: $200/month credit
- Upgrade when: Heavy usage exceeds credit
- Pay-as-you-go pricing applies

## 🆘 Troubleshooting

### Backend Issues

**Database connection fails**
```bash
# Check DATABASE_URL format
# Should be: postgresql://user:pass@host:5432/dbname
```

**DeepSeek API errors**
```python
# Verify NVIDIA_API_KEY is correct
# Check API quotas and limits
```

### Android Issues

**Maps not loading**
- Verify API key is correct
- Check API is enabled in Google Cloud Console
- Ensure billing is set up (even for free tier)

**Backend unreachable**
- Check BASE_URL is correct (include trailing slash)
- Verify Render app is awake (may take 30s+ on free tier)
- Check network connectivity

## ✅ Pre-Launch Checklist

- [ ] Backend deployed and healthy
- [ ] Database migrations complete
- [ ] All environment variables set
- [ ] API endpoints tested
- [ ] Android APK built and signed
- [ ] Maps API key configured
- [ ] Permissions tested
- [ ] Offline mode verified
- [ ] Documentation complete
- [ ] Team trained on system

## 📞 Support

For deployment issues:
1. Check Render logs
2. Review Android Logcat
3. Verify all configuration
4. Test in isolation (backend first, then Android)

---

**Happy Deploying! 🚀**
