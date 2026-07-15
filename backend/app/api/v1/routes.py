from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy.orm import Session
from app.db.database import get_db
from app.api.v1 import schemas
from app.services.web_scraper import WebScraperService
from app.services.ai_service import AIService
from typing import Dict, List, Optional
import asyncio
import uuid
from datetime import datetime, timedelta
import re
import httpx

router = APIRouter()


def _normalize_area_label(area: Optional[str], username: Optional[str]) -> str:
    cleaned_area = (area or "").strip()
    if cleaned_area:
        return cleaned_area
    cleaned_user = (username or "").strip()
    return cleaned_user if cleaned_user else "your area"


def _humanize_username(username: Optional[str]) -> str:
    cleaned = (username or "").strip()
    if not cleaned:
        return "there"
    return cleaned[:1].upper() + cleaned[1:]


def _safe_card_tint(index: int) -> int:
    palette = [0xFF0F4C81, 0xFF124E66, 0xFF2F3E75, 0xFF4A2F73, 0xFF5F3A64, 0xFF5E3C2A, 0xFF204B5A, 0xFF145A78, 0xFF1E4E3D]
    return palette[index % len(palette)]


def _normalize_snippet(text: str, limit: int = 140) -> str:
    cleaned = re.sub(r"\s+", " ", (text or "").strip())
    if len(cleaned) <= limit:
        return cleaned
    return cleaned[: limit - 1].rstrip() + "…"


def _build_items_from_results(results: List[Dict], prefix: str, area_label: str) -> List[schemas.HomeFeedItem]:
    items: List[schemas.HomeFeedItem] = []
    for index, result in enumerate(results):
        title = result.get("title") or f"{prefix} update {index + 1}"
        snippet = result.get("snippet") or result.get("content") or ""
        source = result.get("source", "web")
        subtitle = _normalize_snippet(f"{area_label} • {source} • {snippet}") or f"{area_label} • {source}"
        items.append(
            schemas.HomeFeedItem(
                id=f"{prefix}_{index + 1}",
                title=title,
                subtitle=subtitle,
                card_tint=_safe_card_tint(index),
                progress=max(0.08, min(0.92, 0.82 - (index * 0.18))),
                is_live=index == 0,
            )
        )
    return items


def _fallback_items(area_label: str, title_prefix: str) -> List[schemas.HomeFeedItem]:
    return [
        schemas.HomeFeedItem(
            id=f"{title_prefix}_1",
            title=f"{area_label} safety briefing",
            subtitle=f"{area_label} • live advisory board",
            card_tint=_safe_card_tint(0),
            progress=0.78,
            is_live=True,
        ),
        schemas.HomeFeedItem(
            id=f"{title_prefix}_2",
            title=f"{area_label} commute watch",
            subtitle=f"{area_label} • route attention", 
            card_tint=_safe_card_tint(1),
            progress=0.52,
            is_live=False,
        ),
        schemas.HomeFeedItem(
            id=f"{title_prefix}_3",
            title=f"{area_label} community alerts",
            subtitle=f"{area_label} • neighborhood update",
            card_tint=_safe_card_tint(2),
            progress=0.31,
            is_live=False,
        ),
    ]


def _build_geocode_result(item: Dict) -> schemas.GeocodeResult:
    address = item.get("address") or {}
    name = (item.get("name") or item.get("display_name") or "").split(",")[0].strip() or "Unknown place"
    region = (
        address.get("city")
        or address.get("town")
        or address.get("village")
        or address.get("county")
        or address.get("state")
    )

    return schemas.GeocodeResult(
        name=name,
        region=region,
        lat=float(item.get("lat", 0.0)),
        lng=float(item.get("lon", 0.0)),
        display_name=item.get("display_name"),
    )


async def _collect_home_feed_sources(scraper: WebScraperService, area_label: str, max_results: int) -> List[Dict]:
    queries = [
        f"{area_label} women safety news",
        f"{area_label} crime safety updates",
        f"{area_label} travel advisory safety",
    ]

    ddg_tasks = [scraper.search_duckduckgo(query) for query in queries]
    wiki_task = scraper.search_wikipedia(f"{area_label} safety")

    gathered = await asyncio.gather(*ddg_tasks, wiki_task, return_exceptions=True)
    combined: List[Dict] = []
    seen_keys = set()

    for batch in gathered:
        if isinstance(batch, Exception):
            continue
        for item in batch:
            key = (item.get("title", "").strip().lower(), item.get("url", "").strip().lower())
            if key in seen_keys:
                continue
            seen_keys.add(key)
            combined.append(item)
            if len(combined) >= max_results:
                return combined

    return combined


@router.get("/geocode", response_model=List[schemas.GeocodeResult])
async def geocode_places(q: str = Query(..., min_length=2), limit: int = Query(5, ge=1, le=10)):
    """
    Forward geocoding proxy for place search suggestions in mobile and web clients.
    """
    try:
        async with httpx.AsyncClient(
            timeout=10.0,
            headers={"User-Agent": "WomenSafetyEPS/1.0"}
        ) as client:
            response = await client.get(
                "https://nominatim.openstreetmap.org/search",
                params={
                    "q": q,
                    "format": "jsonv2",
                    "addressdetails": 1,
                    "limit": limit,
                },
            )

        if response.status_code != 200:
            raise HTTPException(status_code=502, detail="Geocoding service unavailable")

        payload = response.json()
        if not isinstance(payload, list):
            return []

        return [_build_geocode_result(item) for item in payload[:limit]]
    except HTTPException:
        raise
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Geocode lookup failed: {str(e)}")


def _build_home_feed(area_label: str, username: Optional[str], results: List[Dict]) -> schemas.HomeFeedResponse:
    display_name = _humanize_username(username)
    featured_source = results[0] if results else None
    featured_description = _normalize_snippet((featured_source or {}).get("snippet") or (featured_source or {}).get("content") or "")

    featured = schemas.HomeFeedFeatured(
        id="featured_home_feed",
        title=f"Latest safety news for {area_label}",
        subtitle=f"Hello {display_name} • personalized bulletin",
        description=featured_description or f"Recent area-based advisories and public updates for {area_label}.",
        preview_url="",
        badge="Live",
    )

    local_updates = _build_items_from_results(results[:3], "local", area_label)
    if not local_updates:
        local_updates = _fallback_items(area_label, "local")

    digest_candidates = results[3:6]
    news_digest = _build_items_from_results(digest_candidates, "news", area_label)
    if not news_digest:
        news_digest = _fallback_items(area_label, "news")

    recommended_actions = [
        schemas.HomeFeedItem(
            id="action_1",
            title="Open map before travel",
            subtitle="Check the safest route for your area",
            card_tint=_safe_card_tint(3),
            progress=0.24,
            is_live=False,
        ),
        schemas.HomeFeedItem(
            id="action_2",
            title="Share your journey",
            subtitle="Send live trip details to trusted contacts",
            card_tint=_safe_card_tint(4),
            progress=0.2,
            is_live=False,
        ),
        schemas.HomeFeedItem(
            id="action_3",
            title="Emergency trigger ready",
            subtitle="Power + volume shortcut remains active",
            card_tint=_safe_card_tint(5),
            progress=0.16,
            is_live=True,
        ),
    ]

    return schemas.HomeFeedResponse(
        featured=featured,
        rails=[
            schemas.HomeFeedSection(id="local_updates", title=f"Top updates near {area_label}", items=local_updates),
            schemas.HomeFeedSection(id="recommended_actions", title="Recommended for you", items=recommended_actions),
            schemas.HomeFeedSection(id="news_digest", title=f"News digest for {area_label}", items=news_digest),
        ],
        updated_at=int(datetime.now().timestamp() * 1000),
        source_area=area_label,
    )

@router.post("/home-feed", response_model=schemas.HomeFeedResponse)
async def home_feed(request: schemas.HomeFeedRequest):
    """
    Fetch live area-based news and safety updates for the Android home screen.
    """
    try:
        scraper = WebScraperService()
        area_label = _normalize_area_label(request.area, request.username)
        results = await _collect_home_feed_sources(scraper, area_label, max(6, request.max_results))
        return _build_home_feed(area_label, request.username, results)
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Home feed generation failed: {str(e)}")

@router.post("/analyze-route", response_model=schemas.RouteAnalysisResponse)
async def analyze_route(
    request: schemas.RouteAnalysisRequest,
    db: Session = Depends(get_db)
):
    """
    Analyze route segments:
    1. Fetch web data for each segment
    2. Generate summaries (can be from local AI or backend)
    3. Use DeepSeek for final safety decision
    """
    try:
        scraper = WebScraperService()
        ai_service = AIService()
        
        segment_results = []
        
        for segment in request.segments:
            # Fetch web data for this segment location
            location_query = f"{segment.road_name} safety crime news"
            web_data = await scraper.fetch_all_sources(location_query, segment)
            
            # Use AI service to analyze and make decision
            result = await ai_service.analyze_segment(
                segment_id=segment.segment_id,
                road_name=segment.road_name,
                web_data=web_data,
                db=db
            )
            
            segment_results.append(result)
        
        return schemas.RouteAnalysisResponse(
            route_id=request.route_id,
            segment_results=segment_results,
            processed_at=int(datetime.now().timestamp() * 1000)
        )
    
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Analysis failed: {str(e)}")

@router.post("/scrape-route")
async def scrape_route(
    request: schemas.RouteAnalysisRequest,
    db: Session = Depends(get_db)
):
    """
    Fetch web data for route segments and return it to the mobile device
    for local on-device LLaMA 3.2-1B summarization.
    """
    try:
        scraper = WebScraperService()
        scrape_results = {}
        
        for segment in request.segments:
            location_query = f"{segment.road_name} safety crime news"
            web_data = await scraper.fetch_all_sources(location_query, segment)
            scrape_results[segment.segment_id] = web_data
            
        return {"route_id": request.route_id, "segment_data": scrape_results}
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Scraping failed: {str(e)}")

@router.post("/get-cached-analysis", response_model=schemas.RouteAnalysisResponse)
async def get_cached_analysis(
    request: schemas.CachedAnalysisRequest,
    db: Session = Depends(get_db)
):
    """
    Retrieve cached analysis results for segments
    """
    from app.db.models import SafetyDecision
    
    try:
        results = []
        
        for segment_id in request.segment_ids:
            # Get latest valid decision
            decision = db.query(SafetyDecision).filter(
                SafetyDecision.segment_id == segment_id,
                SafetyDecision.expires_at > datetime.now()
            ).order_by(SafetyDecision.created_at.desc()).first()
            
            if decision:
                results.append(schemas.SegmentResult(
                    segment_id=decision.segment_id,
                    safety_status=schemas.SafetyStatus(decision.safety_status.value),
                    confidence=decision.confidence,
                    summary=decision.explanation[:200],
                    keywords=decision.keywords or [],
                    crime_types=decision.crime_types or [],
                    explanation=decision.explanation,
                    sources_count=decision.sources_count
                ))
        
        return schemas.RouteAnalysisResponse(
            route_id=str(uuid.uuid4()),
            segment_results=results,
            processed_at=int(datetime.now().timestamp() * 1000)
        )
    
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Cache retrieval failed: {str(e)}")

@router.post("/submit-local-summary", response_model=schemas.SegmentResult)
async def submit_local_summary(
    summary: schemas.LocalSummarySubmission,
    db: Session = Depends(get_db)
):
    """
    Receive local AI summary from mobile device and perform cloud reasoning
    """
    try:
        ai_service = AIService()
        
        # Use DeepSeek to reason over the local summary
        result = await ai_service.reason_from_local_summary(
            segment_id=summary.segment_id,
            summary=summary.summary,
            keywords=summary.keywords,
            crime_types=summary.crime_types,
            severity_hint=summary.severity_hint,
            db=db
        )
        
        return result
    
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Cloud reasoning failed: {str(e)}")

@router.get("/health", response_model=Dict[str, str])
async def health_check(db: Session = Depends(get_db)):
    """
    Health check endpoint
    """
    try:
        # Check database
        db.execute("SELECT 1")
        db_status = "connected"
    except:
        db_status = "disconnected"
    
    return {
        "status": "healthy",
        "database": db_status,
        "ai_service": "available"
    }
