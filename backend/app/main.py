from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from fastapi.responses import FileResponse
from app.api.v1 import routes
from app.core.config import settings
from app.db.database import engine
from app.db import models
import os

# Create database tables
models.Base.metadata.create_all(bind=engine)

app = FastAPI(
    title=settings.APP_NAME,
    version=settings.API_VERSION,
    description="EPS-based Women Safety Backend API"
)

# CORS middleware
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# Include API routes
app.include_router(routes.router, prefix=f"/api/{settings.API_VERSION}")

# Serve website static files
website_dir = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(__file__))), "..", "website")
website_dir = os.path.abspath(website_dir)

if os.path.exists(website_dir):
    @app.get("/")
    async def serve_website():
        return FileResponse(os.path.join(website_dir, "index.html"))
    
    app.mount("/", StaticFiles(directory=website_dir), name="website")
else:
    @app.get("/")
    async def root():
        return {
            "message": "Women Safety EPS Backend API",
            "version": settings.API_VERSION,
            "status": "running"
        }

@app.get("/health")
async def health_check():
    return {"status": "healthy"}

