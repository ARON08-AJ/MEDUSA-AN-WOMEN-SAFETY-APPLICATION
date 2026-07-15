from pydantic import BaseModel, Field
from typing import List, Optional
from enum import Enum
from datetime import datetime

class SafetyStatus(str, Enum):
    SAFE = "SAFE"
    CAUTION = "CAUTION"
    UNSAFE = "UNSAFE"
    UNKNOWN = "UNKNOWN"

# Request Models
class SegmentData(BaseModel):
    segment_id: str
    road_name: str
    start_lat: float
    start_lng: float
    end_lat: float
    end_lng: float
    segment_order: int

class RouteAnalysisRequest(BaseModel):
    route_id: str
    segments: List[SegmentData]

class CachedAnalysisRequest(BaseModel):
    segment_ids: List[str]

class LocalSummarySubmission(BaseModel):
    segment_id: str
    summary: str
    keywords: List[str]
    crime_types: List[str]
    severity_hint: Optional[str] = None

class HomeFeedRequest(BaseModel):
    area: Optional[str] = None
    username: Optional[str] = None
    latitude: Optional[float] = None
    longitude: Optional[float] = None
    max_results: int = 6

class HomeFeedItem(BaseModel):
    id: str
    title: str
    subtitle: str
    card_tint: int
    progress: float = 0.0
    is_live: bool = False

class HomeFeedSection(BaseModel):
    id: str
    title: str
    items: List[HomeFeedItem]

class HomeFeedFeatured(BaseModel):
    id: str
    title: str
    subtitle: str
    description: str
    preview_url: str = ""
    badge: str = "Live"

class HomeFeedResponse(BaseModel):
    featured: HomeFeedFeatured
    rails: List[HomeFeedSection]
    updated_at: int
    source_area: Optional[str] = None

class GeocodeResult(BaseModel):
    name: str
    region: Optional[str] = None
    lat: float
    lng: float
    display_name: Optional[str] = None

# Response Models
class SegmentResult(BaseModel):
    segment_id: str
    safety_status: SafetyStatus
    confidence: float = Field(..., ge=0.0, le=1.0)
    summary: str
    keywords: List[str]
    crime_types: List[str]
    explanation: str
    sources_count: int

class RouteAnalysisResponse(BaseModel):
    route_id: str
    segment_results: List[SegmentResult]
    processed_at: int

class HealthResponse(BaseModel):
    status: str
    database: str
    ai_service: str
