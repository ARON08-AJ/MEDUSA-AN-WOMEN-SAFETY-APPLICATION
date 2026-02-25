"""
Women Safety EPS - Web Server
Serves the website and proxies all external APIs to avoid CORS + keep keys secure.

Endpoints:
  /ors/*         → OpenRouteService (routing, geocoding)
  /api/search    → DuckDuckGo web search
  /api/analyze   → DeepSeek-V3.2 AI analysis (via NVIDIA)

Run: python server.py
"""
from http.server import HTTPServer, SimpleHTTPRequestHandler
import json
import urllib.request
import urllib.error
import urllib.parse
import os
import ssl
import re

# ============ CONFIG ============
ORS_API_KEY = '5b3ce3597851110001cf6248e9b839e4ae884eac934e07c8779d7b5c'
ORS_BASE = 'https://api.openrouteservice.org'
NVIDIA_API_KEY = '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'
NVIDIA_BASE_URL = 'https://integrate.api.nvidia.com/v1'
DEEPSEEK_MODEL = 'meta/llama-3.3-70b-instruct'
DDG_URL = 'https://html.duckduckgo.com/html/'
PORT = 3000

# SSL context that doesn't verify (for proxying)
ssl_ctx = ssl.create_default_context()
ssl_ctx.check_hostname = False
ssl_ctx.verify_mode = ssl.CERT_NONE


class SafetyHandler(SimpleHTTPRequestHandler):
    """Full proxy server for Women Safety EPS website."""

    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=os.path.dirname(os.path.abspath(__file__)), **kwargs)

    # ---- CORS ----
    def _cors_headers(self):
        self.send_header('Access-Control-Allow-Origin', '*')
        self.send_header('Access-Control-Allow-Methods', 'GET, POST, OPTIONS')
        self.send_header('Access-Control-Allow-Headers', 'Content-Type, Authorization')

    def do_OPTIONS(self):
        self.send_response(200)
        self._cors_headers()
        self.end_headers()

    # ---- ROUTING ----
    def do_GET(self):
        print(f"  📡 GET path: {self.path}")
        if self.path.startswith('/ors/'):
            self._proxy_ors_get()
        elif self.path.startswith('/api/search'):
            self._handle_search()
        elif self.path.startswith('/api/places'):
            self._handle_places()
        elif self.path.startswith('/api/geocode'):
            self._handle_geocode()
        elif self.path.startswith('/api/reverse-geocode'):
            self._handle_reverse_geocode()
        else:
            super().do_GET()

    def do_POST(self):
        print(f"  📡 POST path: {self.path}")
        if self.path.startswith('/ors/'):
            self._proxy_ors_post()
        elif self.path.startswith('/api/analyze'):
            self._handle_analyze()
        else:
            self.send_error(404, "Unknown POST endpoint")

    # ==============================
    # ORS PROXY (routing + geocode)
    # ==============================
    def _proxy_ors_get(self):
        try:
            ors_path = self.path[4:]
            url = f"{ORS_BASE}{ors_path}"
            req = urllib.request.Request(url)
            req.add_header('Authorization', ORS_API_KEY)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            with urllib.request.urlopen(req, timeout=30, context=ssl_ctx) as resp:
                data = resp.read()
                self.send_response(200)
                self.send_header('Content-Type', 'application/json')
                self._cors_headers()
                self.end_headers()
                self.wfile.write(data)
        except urllib.error.HTTPError as e:
            self._send_error_response(e.code, e.read().decode('utf-8', errors='replace'))
        except Exception as e:
            self._send_error_response(500, str(e))

    def _proxy_ors_post(self):
        try:
            ors_path = self.path[4:]
            url = f"{ORS_BASE}{ors_path}"
            content_len = int(self.headers.get('Content-Length', 0))
            body = self.rfile.read(content_len) if content_len > 0 else b''
            req = urllib.request.Request(url, data=body, method='POST')
            req.add_header('Content-Type', 'application/json')
            req.add_header('Authorization', ORS_API_KEY)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            with urllib.request.urlopen(req, timeout=30, context=ssl_ctx) as resp:
                data = resp.read()
                self.send_response(200)
                self.send_header('Content-Type', 'application/json')
                self._cors_headers()
                self.end_headers()
                self.wfile.write(data)
        except urllib.error.HTTPError as e:
            self._send_error_response(e.code, e.read().decode('utf-8', errors='replace'))
        except Exception as e:
            self._send_error_response(500, str(e))

    # ==============================
    # WEB SEARCH PROXY (Multi-Source, Cached)
    # ==============================
    _search_cache = {}  # Server-side cache: query → results

    def _handle_search(self):
        """Search multiple sources with server-side caching."""
        try:
            parsed = urllib.parse.urlparse(self.path)
            params = urllib.parse.parse_qs(parsed.query)
            query = params.get('q', [''])[0]

            if not query:
                self._send_json(400, {"error": "Missing 'q' parameter"})
                return

            # Check server-side cache first
            if query in SafetyHandler._search_cache:
                cached = SafetyHandler._search_cache[query]
                print(f"  ⚡ CACHE HIT: {len(cached)} results for: {query[:50]}...")
                self._send_json(200, {"query": query, "results": cached})
                return

            all_results = []

            # Source 1: DuckDuckGo Lite (simpler HTML, more reliable scraping)
            try:
                ddg_results = self._search_ddg_lite(query)
                all_results.extend(ddg_results)
                print(f"    🔎 DDG Lite: {len(ddg_results)} results")
            except Exception as e:
                print(f"  ⚠️  DDG Lite error: {e}")

            # Source 2: Google News RSS Feed
            try:
                news_results = self._search_google_news_rss(query)
                all_results.extend(news_results)
                print(f"    📰 Google News: {len(news_results)} results")
            except Exception as e:
                print(f"  ⚠️  Google News RSS error: {e}")

            # Source 3: Wikipedia
            try:
                wiki_results = self._search_wikipedia(query)
                all_results.extend(wiki_results)
                print(f"    📖 Wikipedia: {len(wiki_results)} results")
            except Exception as e:
                print(f"  ⚠️  Wikipedia error: {e}")

            # Deduplicate by URL
            seen = set()
            unique = []
            for r in all_results:
                if r['url'] not in seen:
                    seen.add(r['url'])
                    unique.append(r)

            print(f"  📊 Search returned {len(unique)} unique results for: {query[:60]}...")
            SafetyHandler._search_cache[query] = unique  # Cache for future requests
            self._send_json(200, {"query": query, "results": unique})

        except Exception as e:
            self._send_json(500, {"error": str(e)})

    def _search_ddg_lite(self, query):
        """Scrape DuckDuckGo Lite (lite.duckduckgo.com) for web links."""
        results = []
        try:
            data = urllib.parse.urlencode({'q': query}).encode('utf-8')
            req = urllib.request.Request('https://lite.duckduckgo.com/lite/', data=data, method='POST')
            req.add_header('User-Agent', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36')
            req.add_header('Content-Type', 'application/x-www-form-urlencoded')

            with urllib.request.urlopen(req, timeout=15, context=ssl_ctx) as resp:
                html = resp.read().decode('utf-8', errors='replace')

            # DDG Lite uses SINGLE quotes: class='result-link'
            links = re.findall(
                r'<a\s+rel=["\']nofollow["\']\s+href=["\']([^"\']+)["\']\s+class=["\']result-link["\']>(.*?)</a>',
                html, re.DOTALL
            )
            
            # Snippets: <td class='result-snippet'>...</td>
            snippets = re.findall(
                r'<td\s+class=["\']result-snippet["\']>(.*?)</td>',
                html, re.DOTALL
            )

            for i, (href, title) in enumerate(links[:10]):
                clean_title = re.sub(r'<[^>]+>', '', title).strip()
                clean_snippet = re.sub(r'<[^>]+>', '', snippets[i]).strip() if i < len(snippets) else ''
                
                if clean_title:
                    results.append({
                        "title": clean_title,
                        "url": href,
                        "snippet": clean_snippet[:500],
                        "source": "DuckDuckGo"
                    })
        except Exception as e:
            print(f"  ⚠️  DDG Lite scraping error: {e}")

        return results

    def _search_google_news_rss(self, query):
        """Fetch Google News RSS feed for real news articles with links."""
        results = []
        try:
            rss_url = f"https://news.google.com/rss/search?q={urllib.parse.quote(query)}&hl=en-IN&gl=IN&ceid=IN:en"
            req = urllib.request.Request(rss_url)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')

            with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
                xml_data = resp.read().decode('utf-8', errors='replace')

            # Parse RSS XML with regex (no lxml dependency)
            items = re.findall(r'<item>(.*?)</item>', xml_data, re.DOTALL)
            for item_xml in items[:8]:
                title_match = re.search(r'<title>(.*?)</title>', item_xml, re.DOTALL)
                link_match = re.search(r'<link/?\s*>(.*?)<', item_xml, re.DOTALL)
                if not link_match:
                    link_match = re.search(r'<link>(.*?)</link>', item_xml, re.DOTALL)
                desc_match = re.search(r'<description>(.*?)</description>', item_xml, re.DOTALL)
                source_match = re.search(r'<source[^>]*>(.*?)</source>', item_xml, re.DOTALL)
                pub_match = re.search(r'<pubDate>(.*?)</pubDate>', item_xml, re.DOTALL)

                if title_match and link_match:
                    title = re.sub(r'<!\[CDATA\[(.*?)\]\]>', r'\1', title_match.group(1)).strip()
                    title = re.sub(r'<[^>]+>', '', title).strip()
                    link = link_match.group(1).strip()
                    
                    # Clean description
                    desc = ''
                    if desc_match:
                        desc = re.sub(r'<!\[CDATA\[(.*?)\]\]>', r'\1', desc_match.group(1))
                        desc = re.sub(r'<[^>]+>', '', desc).strip()[:500]
                    
                    source_name = source_match.group(1).strip() if source_match else 'Google News'
                    pub_date = pub_match.group(1).strip() if pub_match else ''

                    results.append({
                        "title": f"[{source_name}] {title}",
                        "url": link,
                        "snippet": f"{desc} ({pub_date})" if pub_date else desc,
                        "source": source_name
                    })
        except Exception as e:
            print(f"  ⚠️  Google News RSS error: {e}")

        return results

    def _search_wikipedia(self, query):
        """Search Wikipedia API for relevant articles."""
        results = []
        search_url = f"https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch={urllib.parse.quote(query)}&format=json&srlimit=3"
        req = urllib.request.Request(search_url)
        req.add_header('User-Agent', 'WomenSafetyEPS/1.0')

        with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
            data = json.loads(resp.read().decode('utf-8'))

        if 'query' in data and 'search' in data['query']:
            for item in data['query']['search'][:3]:
                snippet = re.sub(r'<[^>]+>', '', item.get('snippet', ''))
                results.append({
                    "title": f"[Wikipedia] {item['title']}",
                    "url": f"https://en.wikipedia.org/wiki/{item['title'].replace(' ', '_')}",
                    "snippet": snippet[:500],
                    "source": "Wikipedia"
                })
        return results

    # ==============================
    # OVERPASS POI PROXY (Root Analysis)
    # ==============================
    def _handle_places(self):
        """Fetch POIs (Bars, Police, etc.) near coordinates using Overpass API."""
        query_params = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        lat = query_params.get('lat', [''])[0]
        lng = query_params.get('lng', [''])[0]
        
        if not lat or not lng:
            self._send_json(400, {"error": "Missing coordinates"})
            return

        # Query for actual nodes within 1000m
        overpass_query = f"""
        [out:json][timeout:15];
        (
          node["amenity"="bar"](around:1000,{lat},{lng});
          node["amenity"="pub"](around:1000,{lat},{lng});
          node["shop"="alcohol"](around:1000,{lat},{lng});
          node["amenity"="police"](around:2000,{lat},{lng});
          node["amenity"="hospital"](around:2000,{lat},{lng});
        );
        out body;
        """
        
        try:
            req = urllib.request.Request(
                "https://overpass-api.de/api/interpreter",
                data=overpass_query.encode('utf-8'),
                method='POST'
            )
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            
            with urllib.request.urlopen(req, timeout=15, context=ssl_ctx) as resp:
                data = json.loads(resp.read().decode('utf-8'))
                
            counts = {
                "bars_and_pubs": 0,
                "alcohol_shops": 0,
                "police_stations": 0,
                "hospitals": 0
            }
            
            for element in data.get('elements', []):
                tags = element.get('tags', {})
                if tags.get('amenity') in ['bar', 'pub']:
                    counts['bars_and_pubs'] += 1
                elif tags.get('shop') == 'alcohol':
                    counts['alcohol_shops'] += 1
                elif tags.get('amenity') == 'police':
                    counts['police_stations'] += 1
                elif tags.get('amenity') == 'hospital':
                    counts['hospitals'] += 1
                    
            self._send_json(200, counts)

        except Exception as e:
            print(f"  ⚠️  Overpass API error: {e}")
            # Return empty counts on failure instead of breaking the pipeline
            self._send_json(200, {"bars_and_pubs": 0, "alcohol_shops": 0, "police_stations": 0, "hospitals": 0})

    # ==============================
    # NOMINATIM GEOCODING PROXY
    # ==============================
    def _handle_geocode(self):
        """Proxy geocoding requests to Nominatim to avoid CORS and set User-Agent."""
        query_params = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        q = query_params.get('q', [''])[0]
        
        if not q:
            self._send_json(400, {"error": "Missing query parameter"})
            return

        url = f"https://nominatim.openstreetmap.org/search?format=json&q={urllib.parse.quote(q)}&limit=5&countrycodes=in&addressdetails=1"
        try:
            req = urllib.request.Request(url)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
                data = json.loads(resp.read().decode('utf-8'))
                
            results = []
            for item in data:
                display_parts = item.get('display_name', '').split(',')
                name = ', '.join(display_parts[:3]).strip()
                region = ', '.join(display_parts[3:5]).strip()
                results.append({
                    "name": name,
                    "region": region,
                    "lat": float(item.get('lat', 0)),
                    "lng": float(item.get('lon', 0))
                })
                
            self._send_json(200, results)
        except Exception as e:
            print(f"  ⚠️  Nominatim API error: {e}")
            self._send_json(500, {"error": str(e)})

    # ==============================
    # NOMINATIM REVERSE GEOCODING PROXY
    # ==============================
    def _handle_reverse_geocode(self):
        """Reverse geocode lat/lng to get actual road/area name."""
        query_params = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        lat = query_params.get('lat', [''])[0]
        lng = query_params.get('lng', [''])[0]
        
        if not lat or not lng:
            self._send_json(400, {"error": "Missing coordinates"})
            return

        url = f"https://nominatim.openstreetmap.org/reverse?format=json&lat={lat}&lon={lng}&zoom=16&addressdetails=1"
        try:
            req = urllib.request.Request(url)
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')
            with urllib.request.urlopen(req, timeout=10, context=ssl_ctx) as resp:
                data = json.loads(resp.read().decode('utf-8'))
                
            address = data.get('address', {})
            result = {
                "road": address.get('road', address.get('pedestrian', '')),
                "suburb": address.get('suburb', address.get('neighbourhood', '')),
                "city": address.get('city', address.get('town', address.get('state_district', ''))),
                "state": address.get('state', ''),
                "display_name": data.get('display_name', '')
            }
            self._send_json(200, result)
        except Exception as e:
            print(f"  ⚠️  Reverse geocode error: {e}")
            self._send_json(200, {"road": "", "suburb": "", "city": "", "state": "", "display_name": ""})

    # ==============================
    # DEEPSEEK AI ANALYSIS PROXY
    # ==============================
    def _handle_analyze(self):
        """Send segment data to DeepSeek-V3.2 for safety classification."""
        try:
            content_len = int(self.headers.get('Content-Length', 0))
            body = json.loads(self.rfile.read(content_len).decode('utf-8'))

            road_name = body.get('road_name', 'Unknown Road')
            web_data = body.get('web_data', [])
            poi_data = body.get('poi_data', {})
            segment_id = body.get('segment_id', 'unknown')

            # Build context from web data
            context_parts = []
            for idx, item in enumerate(web_data[:8], 1):
                context_parts.append(f"Source {idx}:\nTitle: {item.get('title', '')}\nContent: {item.get('snippet', '')[:400]}")
            context = "\n---\n".join(context_parts) if context_parts else "No web data available."

            # Build DeepSeek prompt — human-like reasoning, no rigid rules
            bars_count = poi_data.get('bars_and_pubs', 0)
            alcohol_count = poi_data.get('alcohol_shops', 0)
            police_count = poi_data.get('police_stations', 0)
            hospitals_count = poi_data.get('hospitals', 0)
            sources_count = len(web_data)

            prompt = f"""You are a practical, experienced local woman evaluating road safety in India. Make a balanced, realistic judgment — not paranoid, not naive.

LOCATION: {road_name}

INFRASTRUCTURE AROUND THIS SPOT:
- {bars_count} bars/pubs (risk: drunk people at night)
- {alcohol_count} liquor shops (risk: drunk people)
- {police_count} police stations (PROTECTIVE: you can run there if in danger)
- {hospitals_count} hospitals/clinics (PROTECTIVE: emergency help is available)

NEWS ARTICLES ABOUT THIS AREA ({sources_count} found):
{context}

IMPORTANT — Think about ALL these factors together:
1. RECENCY: Is the news article recent or old? Older incidents may not reflect current safety.
2. PROTECTIVE INFRASTRUCTURE: If there are police stations and hospitals nearby, you CAN get help. This significantly reduces real danger even if incidents have occurred in the district.
3. BUSY vs ISOLATED: A busy commercial area with hospitals and police is safer than an isolated stretch with the same crime history.
4. ACTUAL bars/pubs: If there are 0 bars and 0 liquor shops at THIS spot, there is no alcohol-related risk HERE even if the broader district has issues.
5. DISTRICT vs SPOT: A crime reported in a large district doesn't mean every road in that district is dangerous. Consider if the news is about THIS specific road or the general region.

CLASSIFICATION GUIDE:
- SAFE: No bars nearby + police/hospitals present + no hyper-local crime news = you'd walk comfortably
- CAUTION: Some concerns (crime news in district, or isolated area) but help is accessible = stay alert
- UNSAFE: Bars/liquor nearby + no police + specific crime incidents at this location = avoid alone at night

Respond ONLY with this JSON (no markdown, no thinking tags):
{{"safety_status": "SAFE|CAUTION|UNSAFE", "confidence": 0.0-1.0, "summary": "One natural sentence", "explanation": "2-3 sentences with balanced reasoning, citing sources by name and weighing both risk AND protective factors", "keywords": ["keyword1"], "crime_types": ["type1"]}};"""

            # Call DeepSeek via NVIDIA
            deepseek_body = json.dumps({
                "model": DEEPSEEK_MODEL,
                "messages": [{"role": "user", "content": prompt}],
                "temperature": 0.3,
                "top_p": 0.95,
                "max_tokens": 1024
            }).encode('utf-8')

            req = urllib.request.Request(
                f"{NVIDIA_BASE_URL}/chat/completions",
                data=deepseek_body,
                method='POST'
            )
            req.add_header('Content-Type', 'application/json')
            req.add_header('Authorization', f'Bearer {NVIDIA_API_KEY}')
            req.add_header('User-Agent', 'WomenSafetyEPS/1.0')

            with urllib.request.urlopen(req, timeout=120, context=ssl_ctx) as resp:
                ai_response = json.loads(resp.read().decode('utf-8'))

            content = ai_response['choices'][0]['message']['content']

            # R1 models output thinking processes inside <think> tags. Strip them before parsing.
            content = re.sub(r'<think>.*?</think>', '', content, flags=re.DOTALL).strip()

            # Parse JSON from AI response
            json_match = re.search(r'\{.*\}', content, re.DOTALL)
            if json_match:
                decision = json.loads(json_match.group())
            else:
                decision = {
                    "safety_status": "UNKNOWN",
                    "confidence": 0.5,
                    "summary": content[:200],
                    "explanation": content[:500],
                    "keywords": [], "crime_types": []
                }

            # Add segment_id and sources count
            decision['segment_id'] = segment_id
            decision['sources_count'] = len(web_data)
            self._send_json(200, decision)

        except urllib.error.HTTPError as e:
            error_body = e.read().decode('utf-8', errors='replace')
            print(f"  ❌ DeepSeek API error {e.code}: {error_body[:200]}")
            self._send_json(e.code, {"error": f"AI service error: {error_body[:200]}"})
        except Exception as e:
            print(f"  ❌ Analysis error: {e}")
            self._send_json(500, {
                "segment_id": body.get('segment_id', 'unknown') if 'body' in dir() else 'unknown',
                "safety_status": "UNKNOWN", "confidence": 0.0,
                "summary": "Analysis unavailable", "explanation": str(e),
                "keywords": [], "crime_types": [], "sources_count": 0
            })

    # ---- Helpers ----
    def _send_json(self, status, data):
        self.send_response(status)
        self.send_header('Content-Type', 'application/json')
        self._cors_headers()
        self.end_headers()
        self.wfile.write(json.dumps(data).encode('utf-8'))

    def _send_error_response(self, status, message):
        self.send_response(status)
        self.send_header('Content-Type', 'application/json')
        self._cors_headers()
        self.end_headers()
        self.wfile.write(json.dumps({"error": message}).encode('utf-8'))

    def log_message(self, format, *args):
        msg = format % args
        if '200' in msg or '304' in msg:
            print(f"  ✅ {msg}")
        elif '404' in msg:
            print(f"  ⚠️  {msg}")
        elif '500' in msg:
            print(f"  ❌ {msg}")
        else:
            print(f"  📡 {msg}")


if __name__ == '__main__':
    print("=" * 55)
    print("🛡️  Women Safety EPS - Web Server")
    print("=" * 55)
    print(f"  📁 Serving:  {os.path.abspath(os.path.dirname(__file__))}")
    print(f"  🌐 Website:  http://localhost:{PORT}")
    print(f"  🗺️  ORS:      /ors/* → api.openrouteservice.org")
    print(f"  🔍 Search:   /api/search?q=... → DuckDuckGo")
    print(f"  🧠 AI:       /api/analyze → DeepSeek-V3.2")
    print("=" * 55)
    print("  Press Ctrl+C to stop\n")

    server = HTTPServer(('0.0.0.0', PORT), SafetyHandler)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n  Server stopped.")
        server.server_close()
