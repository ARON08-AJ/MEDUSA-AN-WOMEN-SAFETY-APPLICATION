from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session
from app.db.database import get_db
from app.api.v1 import schemas
from app.services.web_scraper import WebScraperService
from app.services.ai_service import AIService
from typing import Dict
import uuid
from datetime import datetime, timedelta

router = APIRouter()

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
