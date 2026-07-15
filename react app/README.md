# Women Safety EPS React App

This folder is a self-contained React version of the website flow. The React shell mounts the original app UI, styles, logo, service worker, auth, SOS, route planning, contact management, geocoding, places, search, and safety-analysis runtime from files copied into `public/`.

The copied `server.py` serves the production React build and owns the same local API surface as the website:

- `/api/auth/*`
- `/api/contacts`
- `/api/sos/email`
- `/api/search`
- `/api/geocode`
- `/api/reverse-geocode`
- `/api/places`
- `/api/places-bulk`
- `/api/analyze`
- `/ors/*`

## Run

```powershell
npm install
npm run build
npm start
```

Open `http://localhost:3000`.

For Vite development, run the API bridge and dev server separately:

```powershell
npm run api
npm run dev
```

The dev server proxies `/api` and `/ors` to `http://localhost:3000`.
