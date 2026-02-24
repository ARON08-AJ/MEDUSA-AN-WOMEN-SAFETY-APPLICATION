/* ============================================
   WOMEN SAFETY EPS - Web Application
   Autocomplete, Routing, AI Safety Analysis
   ============================================ */

// ============ CONFIG ============
const CONFIG = {
    ORS_BASE_URL: '/ors',
    API_BASE: '/api',
    DEFAULT_CENTER: [12.9716, 77.5946], // Bengaluru
    DEFAULT_ZOOM: 13,
    SEGMENT_CHUNK_SIZE: 10,
    AUTOCOMPLETE_DELAY: 350, // ms debounce
    PARALLEL_BATCH_SIZE: 10,  // Process 3 segments concurrently
};

// ============ STATE ============
const state = {
    map: null,
    routeLayer: null,
    segmentLayers: [],
    markers: [],
    originLatLng: null,
    destinationLatLng: null,
    originName: '',
    destinationName: '',
    routeCoordinates: [],
    segments: [],
    analysisResults: null,
    journeyActive: false,
    currentSegmentIndex: 0,
    autocompleteTimers: {},
    activeDropdown: null,
};

// ============ INIT ============
document.addEventListener('DOMContentLoaded', () => {
    initMap();
    initAutocomplete();
    bindEvents();
    checkOnlineStatus();
});

function initMap() {
    state.map = L.map('map', {
        zoomControl: true,
        attributionControl: true,
    }).setView(CONFIG.DEFAULT_CENTER, CONFIG.DEFAULT_ZOOM);

    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
        attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>',
        maxZoom: 19,
    }).addTo(state.map);

    state.map.on('click', (e) => handleMapClick(e.latlng));
}

// ============ AUTOCOMPLETE ============
function initAutocomplete() {
    const originInput = document.getElementById('originInput');
    const destInput = document.getElementById('destinationInput');

    setupAutocompleteInput(originInput, 'originDropdown', 'origin');
    setupAutocompleteInput(destInput, 'destinationDropdown', 'destination');

    // Clear buttons
    document.getElementById('originClear').addEventListener('click', () => {
        originInput.value = '';
        state.originLatLng = null;
        state.originName = '';
        clearMarkerByType('origin');
        document.getElementById('originClear').classList.add('hidden');
        document.getElementById('originDropdown').classList.add('hidden');
    });
    document.getElementById('destClear').addEventListener('click', () => {
        destInput.value = '';
        state.destinationLatLng = null;
        state.destinationName = '';
        clearMarkerByType('destination');
        document.getElementById('destClear').classList.add('hidden');
        document.getElementById('destinationDropdown').classList.add('hidden');
    });

    // Close dropdowns when clicking outside
    document.addEventListener('click', (e) => {
        if (!e.target.closest('.input-wrapper')) {
            document.getElementById('originDropdown').classList.add('hidden');
            document.getElementById('destinationDropdown').classList.add('hidden');
        }
    });
}

function setupAutocompleteInput(input, dropdownId, type) {
    input.addEventListener('input', (e) => {
        const query = e.target.value.trim();
        const clearBtn = type === 'origin' ? 'originClear' : 'destClear';

        if (query.length > 0) {
            document.getElementById(clearBtn).classList.remove('hidden');
        } else {
            document.getElementById(clearBtn).classList.add('hidden');
            document.getElementById(dropdownId).classList.add('hidden');
            return;
        }

        if (query.length < 2) return;

        // Debounce
        clearTimeout(state.autocompleteTimers[type]);
        state.autocompleteTimers[type] = setTimeout(async () => {
            const results = await geocodeSearch(query);
            renderDropdown(dropdownId, results, type);
        }, CONFIG.AUTOCOMPLETE_DELAY);
    });

    input.addEventListener('focus', () => {
        const query = input.value.trim();
        if (query.length >= 2) {
            const dropdown = document.getElementById(dropdownId);
            if (dropdown.children.length > 0) {
                dropdown.classList.remove('hidden');
            }
        }
    });

    input.addEventListener('keydown', (e) => {
        const dropdown = document.getElementById(dropdownId);
        if (e.key === 'Escape') {
            dropdown.classList.add('hidden');
        }
        if (e.key === 'Enter') {
            e.preventDefault();
            const activeItem = dropdown.querySelector('.autocomplete-item.active');
            if (activeItem) {
                activeItem.click();
            } else if (dropdown.children.length > 0 && !dropdown.classList.contains('hidden')) {
                dropdown.children[0].click();
            }
        }
        if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
            e.preventDefault();
            navigateDropdown(dropdownId, e.key === 'ArrowDown' ? 1 : -1);
        }
    });
}

async function geocodeSearch(query) {
    try {
        // Use our proxy to avoid CORS issues with the Nominatim User-Agent requirement
        const res = await fetch(`${CONFIG.API_BASE}/geocode?q=${encodeURIComponent(query)}`);
        if (!res.ok) return [];
        return await res.json();
    } catch {
        return [];
    }
}

function renderDropdown(dropdownId, results, type) {
    const dropdown = document.getElementById(dropdownId);
    dropdown.innerHTML = '';

    if (results.length === 0) {
        dropdown.innerHTML = '<div class="autocomplete-empty">No results found</div>';
        dropdown.classList.remove('hidden');
        return;
    }

    results.forEach((r, idx) => {
        const item = document.createElement('div');
        item.className = 'autocomplete-item';
        item.innerHTML = `
            <span class="ac-icon">📍</span>
            <div class="ac-text">
                <div class="ac-name">${escapeHtml(r.name)}</div>
                ${r.region ? `<div class="ac-region">${escapeHtml(r.region)}</div>` : ''}
            </div>
        `;
        item.addEventListener('click', () => selectAutocompleteItem(type, r, dropdownId));
        if (idx === 0) item.classList.add('active');
        dropdown.appendChild(item);
    });

    dropdown.classList.remove('hidden');
}

function navigateDropdown(dropdownId, direction) {
    const dropdown = document.getElementById(dropdownId);
    const items = dropdown.querySelectorAll('.autocomplete-item');
    if (items.length === 0) return;

    let activeIdx = -1;
    items.forEach((item, i) => {
        if (item.classList.contains('active')) activeIdx = i;
    });

    items.forEach(item => item.classList.remove('active'));
    let newIdx = activeIdx + direction;
    if (newIdx < 0) newIdx = items.length - 1;
    if (newIdx >= items.length) newIdx = 0;
    items[newIdx].classList.add('active');
    items[newIdx].scrollIntoView({ block: 'nearest' });
}

function selectAutocompleteItem(type, result, dropdownId) {
    const latlng = L.latLng(result.lat, result.lng);
    const inputId = type === 'origin' ? 'originInput' : 'destinationInput';

    document.getElementById(inputId).value = result.name;
    document.getElementById(dropdownId).classList.add('hidden');

    // Clear previous marker of same type
    clearMarkerByType(type);

    if (type === 'origin') {
        state.originLatLng = latlng;
        state.originName = result.name;
        addMarker(latlng, 'origin', `📍 ${result.name}`);
    } else {
        state.destinationLatLng = latlng;
        state.destinationName = result.name;
        addMarker(latlng, 'destination', `🏁 ${result.name}`);
    }

    // Fly to location
    state.map.flyTo(latlng, 15, { duration: 1.2 });
}

function clearMarkerByType(type) {
    state.markers = state.markers.filter(m => {
        if (m._type === type) {
            state.map.removeLayer(m);
            return false;
        }
        return true;
    });
}

// ============ EVENTS ============
function bindEvents() {
    document.getElementById('btnGetRoute').addEventListener('click', handleGetRoute);
    document.getElementById('btnAnalyze').addEventListener('click', handleAnalyzeRoute);
    document.getElementById('btnStartJourney').addEventListener('click', handleStartJourney);
    document.getElementById('btnStopJourney').addEventListener('click', handleStopJourney);
    document.getElementById('btnClearRoute').addEventListener('click', handleClearRoute);
    document.getElementById('btnCloseResults').addEventListener('click', () => {
        document.getElementById('resultsPanel').classList.add('hidden');
    });
    document.getElementById('btnDismissAlert').addEventListener('click', () => {
        document.getElementById('alertToast').classList.add('hidden');
    });

    window.addEventListener('online', () => updateConnectionStatus(true));
    window.addEventListener('offline', () => updateConnectionStatus(false));
}

function checkOnlineStatus() {
    updateConnectionStatus(navigator.onLine);
}

function updateConnectionStatus(online) {
    const badge = document.getElementById('connectionStatus');
    const text = badge.querySelector('.status-text');
    badge.className = online ? 'status-badge online' : 'status-badge offline';
    text.textContent = online ? 'Online' : 'Offline';
}

// ============ MAP INTERACTIONS ============
function handleMapClick(latlng) {
    if (!state.originLatLng) {
        state.originLatLng = latlng;
        state.originName = `${latlng.lat.toFixed(5)}, ${latlng.lng.toFixed(5)}`;
        addMarker(latlng, 'origin', '📍 Start');
        document.getElementById('originInput').value = state.originName;
        document.getElementById('originClear').classList.remove('hidden');
    } else if (!state.destinationLatLng) {
        state.destinationLatLng = latlng;
        state.destinationName = `${latlng.lat.toFixed(5)}, ${latlng.lng.toFixed(5)}`;
        addMarker(latlng, 'destination', '🏁 End');
        document.getElementById('destinationInput').value = state.destinationName;
        document.getElementById('destClear').classList.remove('hidden');
    }
}

function addMarker(latlng, type, label) {
    const color = type === 'origin' ? '#10b981' : '#ef4444';
    const icon = L.divIcon({
        className: 'custom-marker',
        html: `<div style="
            width: 32px; height: 32px;
            background: ${color};
            border-radius: 50% 50% 50% 0;
            transform: rotate(-45deg);
            display: flex; align-items: center; justify-content: center;
            box-shadow: 0 4px 15px ${color}66;
            border: 3px solid white;
        "><span style="transform: rotate(45deg); font-size: 12px; color: white; font-weight: bold;">${type === 'origin' ? 'A' : 'B'}</span></div>`,
        iconSize: [32, 32],
        iconAnchor: [16, 32],
    });

    const marker = L.marker(latlng, { icon }).addTo(state.map);
    marker._type = type;
    marker.bindPopup(`<b>${label}</b><br>${latlng.lat.toFixed(5)}, ${latlng.lng.toFixed(5)}`);
    state.markers.push(marker);
}

// ============ ROUTING ============
async function handleGetRoute() {
    // If origin/dest not set from autocomplete, try geocoding input text
    if (!state.originLatLng) {
        const originText = document.getElementById('originInput').value.trim();
        if (originText) {
            const coords = parseCoords(originText);
            if (coords) {
                state.originLatLng = L.latLng(coords.lat, coords.lng);
                state.originName = originText;
                addMarker(state.originLatLng, 'origin', '📍 Start');
            } else {
                const results = await geocodeSearch(originText);
                if (results.length > 0) {
                    selectAutocompleteItem('origin', results[0], 'originDropdown');
                }
            }
        }
    }

    if (!state.destinationLatLng) {
        const destText = document.getElementById('destinationInput').value.trim();
        if (destText) {
            const coords = parseCoords(destText);
            if (coords) {
                state.destinationLatLng = L.latLng(coords.lat, coords.lng);
                state.destinationName = destText;
                addMarker(state.destinationLatLng, 'destination', '🏁 End');
            } else {
                const results = await geocodeSearch(destText);
                if (results.length > 0) {
                    selectAutocompleteItem('destination', results[0], 'destinationDropdown');
                }
            }
        }
    }

    if (!state.originLatLng || !state.destinationLatLng) {
        showAlert('warning', '⚠️ Missing Locations', 'Type a place name or click on the map to set start and end points.');
        return;
    }

    try {
        showAlert('info', '🗺️ Finding Route', 'Calculating the best route...');
        const route = await fetchRoute(state.originLatLng, state.destinationLatLng);
        displayRoute(route);
        hideAlert();
    } catch (err) {
        showAlert('error', '❌ Route Error', err.message || 'Failed to find route.');
    }
}

function parseCoords(text) {
    if (!text) return null;
    const parts = text.split(',').map(s => parseFloat(s.trim()));
    if (parts.length === 2 && !isNaN(parts[0]) && !isNaN(parts[1])) {
        return { lat: parts[0], lng: parts[1] };
    }
    return null;
}

async function fetchRoute(origin, destination) {
    // Use OSRM (free, no API key needed) for routing
    const url = `https://router.project-osrm.org/route/v1/foot/${origin.lng},${origin.lat};${destination.lng},${destination.lat}?overview=full&geometries=geojson&steps=true`;
    const res = await fetch(url);

    if (!res.ok) {
        const errText = await res.text().catch(() => '');
        throw new Error(`Route service error ${res.status}: ${errText}`);
    }

    const data = await res.json();
    if (!data.routes || data.routes.length === 0) {
        throw new Error('No route found between these locations');
    }

    const route = data.routes[0];
    const coords = route.geometry.coordinates.map(c => [c[1], c[0]]); // [lat, lng]

    return {
        coordinates: coords,
        distance: route.distance || 0,
        duration: route.duration || 0,
    };
}

function displayRoute(route) {
    clearRouteDisplay();
    state.routeCoordinates = route.coordinates;

    state.routeLayer = L.polyline(route.coordinates, {
        color: '#8b5cf6',
        weight: 5,
        opacity: 0.85,
        smoothFactor: 1,
    }).addTo(state.map);

    state.map.fitBounds(state.routeLayer.getBounds(), { padding: [60, 60] });
    createSegments(route.coordinates);

    document.getElementById('routeDistance').textContent = formatDistance(route.distance);
    document.getElementById('routeDuration').textContent = formatDuration(route.duration);
    document.getElementById('routeSegments').textContent = state.segments.length;
    document.getElementById('controlPanel').classList.remove('hidden');
}

function createSegments(coordinates) {
    state.segments = [];
    const chunkSize = CONFIG.SEGMENT_CHUNK_SIZE;

    for (let i = 0; i < coordinates.length - 1; i += chunkSize) {
        const startIdx = i;
        const endIdx = Math.min(i + chunkSize, coordinates.length - 1);
        state.segments.push({
            segment_id: generateId(),
            road_name: `${state.originName || 'A'} → ${state.destinationName || 'B'} (Seg ${state.segments.length + 1})`,
            start_lat: coordinates[startIdx][0],
            start_lng: coordinates[startIdx][1],
            end_lat: coordinates[endIdx][0],
            end_lng: coordinates[endIdx][1],
            segment_order: state.segments.length,
            coordinates: coordinates.slice(startIdx, endIdx + 1),
        });
    }
}

// ============ SAFETY ANALYSIS (Hyper-Parallel Pipeline) ============

// Global search cache — same query across segments won't hit the API twice
const _searchCache = new Map();

async function cachedSearch(query) {
    if (_searchCache.has(query)) return _searchCache.get(query);
    try {
        const res = await fetch(`${CONFIG.API_BASE}/search?q=${encodeURIComponent(query)}`);
        if (res.ok) {
            const data = await res.json();
            const results = data.results || [];
            _searchCache.set(query, results);
            return results;
        }
    } catch { }
    _searchCache.set(query, []);
    return [];
}

/** Analyze a single segment — optimized for speed */
async function analyzeOneSegment(seg, index, progressCallback) {
    const midPointIdx = Math.floor(seg.coordinates.length / 2);
    const midLat = seg.coordinates[midPointIdx][0];
    const midLng = seg.coordinates[midPointIdx][1];

    // Step 1: Reverse geocode + POI scan — fully parallel
    let geoData = { road: '', suburb: '', city: '', state: '' };
    let poiData = { bars_and_pubs: 0, alcohol_shops: 0, police_stations: 0, hospitals: 0 };

    try {
        const [geoRes, poiRes] = await Promise.all([
            fetch(`${CONFIG.API_BASE}/reverse-geocode?lat=${midLat}&lng=${midLng}`).catch(() => null),
            fetch(`${CONFIG.API_BASE}/places?lat=${midLat}&lng=${midLng}`).catch(() => null)
        ]);
        if (geoRes && geoRes.ok) { try { geoData = await geoRes.json(); } catch { } }
        if (poiRes && poiRes.ok) { try { poiData = await poiRes.json(); } catch { } }
    } catch { }

    // Step 2: Build ONE smart search query (not 3) using the best locality name
    const road = geoData.road || '';
    const suburb = geoData.suburb || '';
    const city = geoData.city || '';
    const locationLabel = [road, suburb, city].filter(Boolean).join(', ');

    // Pick the single most useful query — prioritize suburb+city (most relevant for crime news)
    let searchQuery;
    if (suburb && city) searchQuery = `${suburb} ${city} women safety crime news`;
    else if (city) searchQuery = `${city} women safety crime harassment news`;
    else searchQuery = `${seg.road_name} safety crime news India`;

    // Step 3: Cached search — if another segment already searched the same suburb, reuse it instantly
    const webData = await cachedSearch(searchQuery);
    progressCallback('search_done');

    // Step 4: AI analysis
    let decision;
    const actualRoadName = locationLabel || seg.road_name;
    try {
        const analyzeRes = await fetch(`${CONFIG.API_BASE}/analyze`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                segment_id: seg.segment_id,
                road_name: actualRoadName,
                web_data: webData,
                poi_data: poiData
            }),
        });

        if (analyzeRes.ok) {
            decision = await analyzeRes.json();
        } else {
            throw new Error(`AI returned ${analyzeRes.status}`);
        }
    } catch (e) {
        console.warn(`AI analysis failed for segment ${index + 1}:`, e);
        decision = {
            segment_id: seg.segment_id,
            safety_status: 'UNKNOWN',
            confidence: 0.0,
            summary: 'Analysis unavailable',
            explanation: `Could not analyze: ${e.message}`,
            keywords: [], crime_types: [],
        };
    }

    // Attach metadata for transparent UI
    decision.poi_data = poiData;
    decision.sources = webData;
    decision.sources_count = webData.length;

    progressCallback('ai_done');
    return decision;
}

async function handleAnalyzeRoute() {
    if (state.segments.length === 0) {
        showAlert('warning', '⚠️ No Route', 'Find a route first before analyzing.');
        return;
    }

    const progressPanel = document.getElementById('analysisProgress');
    const progressBar = document.getElementById('progressBar');
    const progressText = document.getElementById('progressText');
    const progressDetails = document.getElementById('progressDetails');

    progressPanel.classList.remove('hidden');
    progressBar.style.width = '0%';
    _searchCache.clear(); // Fresh cache for each analysis run

    const total = state.segments.length;
    const batchSize = CONFIG.PARALLEL_BATCH_SIZE;
    let completed = 0;
    const allResults = new Array(total);
    const startTime = Date.now();

    try {
        // Process in parallel batches of PARALLEL_BATCH_SIZE
        for (let batchStart = 0; batchStart < total; batchStart += batchSize) {
            const batchEnd = Math.min(batchStart + batchSize, total);
            const batchIndices = [];
            for (let i = batchStart; i < batchEnd; i++) batchIndices.push(i);

            progressText.textContent = `⚡ Batch ${Math.floor(batchStart / batchSize) + 1}/${Math.ceil(total / batchSize)} — Analyzing segments ${batchStart + 1}–${batchEnd}...`;
            progressDetails.textContent = `${batchSize} segments processed in parallel (Search + POI + AI)`;

            const batchPromises = batchIndices.map(i => {
                return analyzeOneSegment(state.segments[i], i, (stage) => {
                    if (stage === 'ai_done') {
                        completed++;
                        const pct = (completed / total) * 100;
                        progressBar.style.width = `${pct}%`;
                        const elapsed = (Date.now() - startTime) / 1000;
                        const speed = (completed / elapsed).toFixed(1);
                        const remaining = Math.ceil((total - completed) / (completed / elapsed));
                        progressDetails.textContent = `✅ ${completed}/${total} done · ${speed} seg/s · ~${remaining}s left`;
                    }
                });
            });

            const batchResults = await Promise.all(batchPromises);
            batchResults.forEach((result, idx) => {
                allResults[batchIndices[idx]] = result;
            });
        }

        // Done!
        const analysisData = {
            route_id: generateId(),
            segment_results: allResults,
            processed_at: Date.now(),
        };

        state.analysisResults = analysisData;
        progressBar.style.width = '100%';
        progressText.textContent = '✅ Analysis complete!';
        progressDetails.textContent = `${allResults.length} segments analyzed across ${Math.ceil(total / batchSize)} batches`;

        setTimeout(() => {
            progressPanel.classList.add('hidden');
            displayResults(analysisData);
            colorizeRoute(analysisData.segment_results);
            document.getElementById('btnStartJourney').classList.remove('hidden');
        }, 800);

    } catch (err) {
        progressPanel.classList.add('hidden');
        showAlert('error', '❌ Analysis Failed', err.message);
    }
}

function displayResults(data) {
    const panel = document.getElementById('resultsPanel');
    const overallDiv = document.getElementById('overallSafety');
    const segmentListDiv = document.getElementById('segmentList');

    const results = data.segment_results;
    let unsafeCount = 0, cautionCount = 0, safeCount = 0, totalConfidence = 0;

    results.forEach(r => {
        totalConfidence += (r.confidence || 0);
        switch ((r.safety_status || '').toUpperCase()) {
            case 'UNSAFE': unsafeCount++; break;
            case 'CAUTION': cautionCount++; break;
            case 'SAFE': safeCount++; break;
        }
    });

    const avgConfidence = results.length > 0 ? (totalConfidence / results.length) : 0;
    let overallStatus, overallClass, overallIcon;

    if (unsafeCount > 0) { overallStatus = 'UNSAFE'; overallClass = 'unsafe'; overallIcon = '🔴'; }
    else if (cautionCount > 0) { overallStatus = 'CAUTION'; overallClass = 'caution'; overallIcon = '🟡'; }
    else { overallStatus = 'SAFE'; overallClass = 'safe'; overallIcon = '🟢'; }

    overallDiv.className = `overall-safety ${overallClass}`;
    overallDiv.innerHTML = `
        <div class="overall-status">${overallIcon} ${overallStatus}</div>
        <div class="overall-confidence">
            Confidence: ${(avgConfidence * 100).toFixed(0)}% ·
            ${safeCount} safe, ${cautionCount} caution, ${unsafeCount} unsafe segments
        </div>
    `;

    segmentListDiv.innerHTML = '';
    results.forEach((r, idx) => {
        const status = (r.safety_status || 'UNKNOWN').toUpperCase();
        const statusClass = status.toLowerCase();
        const card = document.createElement('div');
        card.className = 'segment-card';

        const pd = r.poi_data || { bars_and_pubs: 0, alcohol_shops: 0, police_stations: 0, hospitals: 0 };
        const totalRisks = pd.bars_and_pubs + pd.alcohol_shops;
        const totalSafety = pd.police_stations + pd.hospitals;
        const sources = r.sources || [];
        const sourcesId = `sources-${idx}`;

        // Build sources HTML — show actual referenced websites like Google AI mode
        let sourcesHtml = '';
        if (sources.length > 0) {
            sourcesHtml = `
                <div class="sources-toggle" onclick="document.getElementById('${sourcesId}').classList.toggle('hidden'); this.querySelector('.toggle-arrow').classList.toggle('rotated')">
                    <span class="toggle-arrow">▶</span>
                    <span>📚 ${sources.length} Sources Referenced — Click to view</span>
                </div>
                <div id="${sourcesId}" class="sources-panel hidden">
                    ${sources.map((s, si) => `
                        <div class="source-item">
                            <div class="source-header">
                                <span class="source-index">${si + 1}</span>
                                <a href="${escapeHtml(s.url || '#')}" target="_blank" rel="noopener" class="source-title">${escapeHtml(s.title || 'Untitled')}</a>
                            </div>
                            <div class="source-snippet">${escapeHtml(s.snippet || '')}</div>
                            <div class="source-footer">
                                <span class="source-badge ${(s.source || '').toLowerCase().replace(/\s+/g, '-')}">${escapeHtml(s.source || 'Web')}</span>
                                <span class="source-url">${escapeHtml(s.url || '')}</span>
                            </div>
                        </div>
                    `).join('')}
                </div>
            `;
        }

        // Build POI detail breakdown
        let poiDetailHtml = '';
        if (totalRisks > 0 || totalSafety > 0) {
            poiDetailHtml = `
                <div class="poi-breakdown">
                    ${pd.bars_and_pubs > 0 ? `<span class="poi-tag risk">🍺 ${pd.bars_and_pubs} Bars/Pubs</span>` : ''}
                    ${pd.alcohol_shops > 0 ? `<span class="poi-tag risk">🍷 ${pd.alcohol_shops} Liquor Shops</span>` : ''}
                    ${pd.police_stations > 0 ? `<span class="poi-tag safe">🚔 ${pd.police_stations} Police</span>` : ''}
                    ${pd.hospitals > 0 ? `<span class="poi-tag safe">🏥 ${pd.hospitals} Hospitals</span>` : ''}
                </div>
            `;
        }

        card.innerHTML = `
            <div class="segment-card-header">
                <span class="segment-number">Segment ${idx + 1}</span>
                <span class="safety-badge ${statusClass}">${getStatusIcon(status)} ${status}</span>
            </div>
            <div class="segment-summary">${escapeHtml(r.explanation || r.summary || 'No details')}</div>
            <div class="segment-meta">
                <span>🍷 ${totalRisks} Risk</span>
                <span>🚓 ${totalSafety} Safe</span>
                <span>📊 ${((r.confidence || 0) * 100).toFixed(0)}%</span>
                <span>📚 ${sources.length} Refs</span>
            </div>
            ${poiDetailHtml}
            <div class="segment-keywords">
                ${(r.keywords || []).slice(0, 5).map(k => `<span class="keyword-tag">${escapeHtml(k)}</span>`).join('')}
            </div>
            ${sourcesHtml}
        `;
        card.addEventListener('click', (e) => {
            // Don't zoom if user clicks on a link or the sources toggle
            if (e.target.tagName === 'A' || e.target.closest('.sources-toggle') || e.target.closest('.sources-panel')) return;
            const seg = state.segments[idx];
            if (seg) {
                state.map.fitBounds(L.latLngBounds(
                    [seg.start_lat, seg.start_lng], [seg.end_lat, seg.end_lng]
                ), { padding: [50, 50], maxZoom: 16 });
            }
        });
        segmentListDiv.appendChild(card);
    });

    panel.classList.remove('hidden');
}

function colorizeRoute(results) {
    state.segmentLayers.forEach(l => state.map.removeLayer(l));
    state.segmentLayers = [];
    if (state.routeLayer) { state.map.removeLayer(state.routeLayer); state.routeLayer = null; }

    results.forEach((r, idx) => {
        const seg = state.segments[idx];
        if (!seg || !seg.coordinates) return;
        const status = (r.safety_status || 'UNKNOWN').toUpperCase();
        const color = getStatusColor(status);
        const line = L.polyline(seg.coordinates, {
            color, weight: 6, opacity: 0.9, smoothFactor: 1,
        }).addTo(state.map);
        line.bindPopup(`
            <div style="font-family:Inter,sans-serif;">
                <b>Segment ${idx + 1}</b><br>
                Status: <b style="color:${color}">${status}</b><br>
                Confidence: ${((r.confidence || 0) * 100).toFixed(0)}%<br>
                ${r.summary || ''}
            </div>
        `);
        state.segmentLayers.push(line);
    });
}

// ============ JOURNEY TRACKING ============
function handleStartJourney() {
    state.journeyActive = true;
    state.currentSegmentIndex = 0;
    document.getElementById('btnStartJourney').classList.add('hidden');
    document.getElementById('btnStopJourney').classList.remove('hidden');
    document.getElementById('journeyTracker').classList.remove('hidden');
    updateJourneyUI();
    simulateJourney();
}

function handleStopJourney() {
    state.journeyActive = false;
    document.getElementById('btnStopJourney').classList.add('hidden');
    document.getElementById('btnStartJourney').classList.remove('hidden');
    document.getElementById('journeyTracker').classList.add('hidden');
}

function simulateJourney() {
    if (!state.journeyActive) return;
    if (state.currentSegmentIndex >= state.segments.length) {
        showAlert('success', '✅ Journey Complete', 'You have safely reached your destination!');
        handleStopJourney();
        return;
    }

    updateJourneyUI();

    if (state.analysisResults) {
        const result = state.analysisResults.segment_results[state.currentSegmentIndex];
        if (result) {
            const status = (result.safety_status || '').toUpperCase();
            if (status === 'UNSAFE') showAlert('unsafe', '🚨 Entering Unsafe Area', result.explanation || 'Exercise extreme caution.');
            else if (status === 'CAUTION') showAlert('caution', '⚡ Exercise Caution', result.explanation || 'Stay alert.');
        }
    }

    if (state.segmentLayers[state.currentSegmentIndex]) {
        state.segmentLayers[state.currentSegmentIndex].setStyle({ weight: 10, opacity: 1 });
    }

    state.currentSegmentIndex++;
    setTimeout(() => simulateJourney(), 3000);
}

function updateJourneyUI() {
    document.getElementById('currentSegment').textContent = `${state.currentSegmentIndex + 1} / ${state.segments.length}`;
    if (state.analysisResults) {
        const result = state.analysisResults.segment_results[state.currentSegmentIndex];
        if (result) {
            const badge = document.getElementById('currentSafety');
            const status = (result.safety_status || 'UNKNOWN').toUpperCase();
            badge.textContent = status;
            badge.className = `stat-value safety-badge ${status.toLowerCase()}`;
        }
    }
}

// ============ CLEAR ============
function handleClearRoute() {
    clearRouteDisplay();
    state.originLatLng = null;
    state.destinationLatLng = null;
    state.originName = '';
    state.destinationName = '';
    state.routeCoordinates = [];
    state.segments = [];
    state.analysisResults = null;
    state.markers.forEach(m => state.map.removeLayer(m));
    state.markers = [];
    document.getElementById('originInput').value = '';
    document.getElementById('destinationInput').value = '';
    document.getElementById('originClear').classList.add('hidden');
    document.getElementById('destClear').classList.add('hidden');
    document.getElementById('controlPanel').classList.add('hidden');
    document.getElementById('resultsPanel').classList.add('hidden');
    document.getElementById('journeyTracker').classList.add('hidden');
    document.getElementById('btnStartJourney').classList.add('hidden');
    document.getElementById('btnStopJourney').classList.add('hidden');
    handleStopJourney();
}

function clearRouteDisplay() {
    if (state.routeLayer) { state.map.removeLayer(state.routeLayer); state.routeLayer = null; }
    state.segmentLayers.forEach(l => state.map.removeLayer(l));
    state.segmentLayers = [];
}

// ============ ALERTS ============
function showAlert(type, title, message) {
    const toast = document.getElementById('alertToast');
    const icon = document.querySelector('.alert-icon');
    const titleEl = document.getElementById('alertTitle');
    const msgEl = document.getElementById('alertMessage');

    toast.className = 'alert-toast';
    switch (type) {
        case 'unsafe': toast.classList.add('unsafe-alert'); icon.textContent = '🚨'; break;
        case 'caution': toast.classList.add('caution-alert'); icon.textContent = '⚡'; break;
        case 'error': toast.classList.add('unsafe-alert'); icon.textContent = '❌'; break;
        case 'success': icon.textContent = '✅'; break;
        case 'info': icon.textContent = '🗺️'; break;
        default: icon.textContent = '⚠️';
    }

    titleEl.textContent = title;
    msgEl.textContent = message;
    toast.classList.remove('hidden');
    clearTimeout(state.alertTimeout);
    state.alertTimeout = setTimeout(() => hideAlert(), 5000);
}

function hideAlert() {
    document.getElementById('alertToast').classList.add('hidden');
}

// ============ HELPERS ============
function formatDistance(m) { return m >= 1000 ? `${(m / 1000).toFixed(1)} km` : `${Math.round(m)} m`; }
function formatDuration(s) {
    const mins = Math.round(s / 60);
    return mins >= 60 ? `${Math.floor(mins / 60)}h ${mins % 60}m` : `${mins} min`;
}
function getStatusColor(s) {
    switch (s) { case 'SAFE': return '#10b981'; case 'CAUTION': return '#f59e0b'; case 'UNSAFE': return '#ef4444'; default: return '#6b7280'; }
}
function getStatusIcon(s) {
    switch (s) { case 'SAFE': return '🟢'; case 'CAUTION': return '🟡'; case 'UNSAFE': return '🔴'; default: return '⚪'; }
}
function generateId() {
    return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
        const r = (Math.random() * 16) | 0;
        return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16);
    });
}
function escapeHtml(str) {
    const div = document.createElement('div');
    div.textContent = str || '';
    return div.innerHTML;
}
