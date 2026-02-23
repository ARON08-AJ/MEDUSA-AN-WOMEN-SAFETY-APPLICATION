from sqlalchemy import Column, String, Float, Integer, DateTime, Text, JSON, Enum, Boolean
from sqlalchemy.sql import func
from app.db.database import Base
import enum

class SafetyStatusEnum(str, enum.Enum):
    SAFE = "SAFE"
    CAUTION = "CAUTION"
    UNSAFE = "UNSAFE"
    UNKNOWN = "UNKNOWN"

class RoadSegment(Base):
    __tablename__ = "road_segments"
    
    segment_id = Column(String, primary_key=True, index=True)
    road_name = Column(String, nullable=False)
    start_lat = Column(Float, nullable=False)
    start_lng = Column(Float, nullable=False)
    end_lat = Column(Float, nullable=False)
    end_lng = Column(Float, nullable=False)
    segment_order = Column(Integer, nullable=False)
    estimated_distance = Column(Float)
    safety_status = Column(Enum(SafetyStatusEnum), default=SafetyStatusEnum.UNKNOWN)
    confidence = Column(Float, default=0.0)
    explanation = Column(Text)
    last_updated = Column(DateTime(timezone=True), server_default=func.now(), onupdate=func.now())
    created_at = Column(DateTime(timezone=True), server_default=func.now())

class WebReport(Base):
    __tablename__ = "web_reports"
    
    report_id = Column(String, primary_key=True, index=True)
    segment_id = Column(String, index=True, nullable=False)
    source_type = Column(String)  # "duckduckgo", "wikipedia", "crime_data"
    url = Column(Text)
    title = Column(Text)
    content = Column(Text)
    snippet = Column(Text)
    published_date = Column(String)
    fetched_at = Column(DateTime(timezone=True), server_default=func.now())
    is_relevant = Column(Boolean, default=True)

class Summary(Base):
    __tablename__ = "summaries"
    
    summary_id = Column(String, primary_key=True, index=True)
    segment_id = Column(String, index=True, nullable=False)
    report_id = Column(String, index=True)
    raw_content = Column(Text)
    summary_text = Column(Text)
    keywords = Column(JSON)  # List of keywords
    crime_types = Column(JSON)  # List of crime types
    severity_hint = Column(String)  # "high", "medium", "low"
    model_used = Column(String)  # "llama-3.2-1b" or "local"
    created_at = Column(DateTime(timezone=True), server_default=func.now())

class SafetyDecision(Base):
    __tablename__ = "safety_decisions"
    
    decision_id = Column(String, primary_key=True, index=True)
    segment_id = Column(String, index=True, nullable=False)
    route_id = Column(String, index=True)
    safety_status = Column(Enum(SafetyStatusEnum), nullable=False)
    confidence = Column(Float, nullable=False)
    explanation = Column(Text, nullable=False)
    keywords = Column(JSON)
    crime_types = Column(JSON)
    sources_count = Column(Integer, default=0)
    model_used = Column(String, default="deepseek-v3.2")
    reasoning_content = Column(Text)  # DeepSeek's reasoning process
    created_at = Column(DateTime(timezone=True), server_default=func.now())
    expires_at = Column(DateTime(timezone=True))
