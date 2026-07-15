# Women Safety EPS - Project Documentation

## 1. Overview
**Women Safety EPS (Edge Protection System)** is an AI-powered route intelligence platform designed for proactive safety monitoring. It provides real-time safety analysis of user routes using advanced AI models, live journey tracking, and an integrated SOS emergency alert system.

---

## 2. Key Features & Workflows

### 2.1. Main Dashboard & Map Interface
The application features a modern, dark-themed glassmorphism UI over a responsive map. Users have immediate access to their connection status, account settings, and route planning tools.
> **[📸 Insert Screenshot 1: Main dashboard showing the loaded map, Medusa logo, top header, and empty search panel]**

### 2.2. User Authentication
A secure account system allows users to log in or register, ensuring their emergency contacts and journey telemetry securely sync across sessions.
> **[📸 Insert Screenshot 2: Auth modal showing the "Sign In" or "Create Account" form]**

### 2.3. Route Planning with Autocomplete
Users can type their starting point and destination using a fast autocomplete search backed by OpenRouteService, or use their live GPS location.
> **[📸 Insert Screenshot 3: Search panel with origin/destination entered, showing the autocomplete dropdown list]**

### 2.4. AI-Powered Safety Analysis
When a route is requested, the system divides it into checkpoints and leverages an AI model (via DeepSeek/NVIDIA) to analyze area safety. It outputs a color-coded status (🟢 Safe, 🟡 Caution, 🔴 Unsafe) and contextual explanations.
> **[📸 Insert Screenshot 4: Map showing the drawn route, alongside the Right-Side "Safety Analysis" panel detailing checkpoint risks]**

### 2.5. Live Journey Tracking
During an active trip, the Journey HUD appears at the top of the screen. It tracks the user's live location, distance remaining, ETA, and progress through safety checkpoints.
> **[📸 Insert Screenshot 5: Journey Tracker HUD active, showing speed, distance, and the live pulsing location marker on the map]**

### 2.6. SOS Emergency System
The SOS system can be triggered manually via the floating button or automatically if the user goes offline or enters a severe threat area. It displays a 10-second countdown (giving a chance to cancel) before dispatching live location links to all emergency contacts via email and WhatsApp.
> **[📸 Insert Screenshot 6: The full-screen red SOS Alert overlay with the 10-second countdown visible]**

### 2.7. Emergency Contacts Management
Users can easily manage their trusted contacts. The system automatically syncs these to the user's database profile and falls back to local storage if tracking offline.
> **[📸 Insert Screenshot 7: The Emergency Contacts modal showing a list of saved names, phone numbers, and emails]**

### 2.8. Offline Mode & PWA
A built-in Service Worker caches map tiles and core UI assets, meaning the app shell remains accessible even if the user drops out of cellular network coverage.
> **[📸 Insert Screenshot 8: The app running with the connection badge showing "📵 Offline" but UI intact]**