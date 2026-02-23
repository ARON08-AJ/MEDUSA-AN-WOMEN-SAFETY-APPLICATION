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
