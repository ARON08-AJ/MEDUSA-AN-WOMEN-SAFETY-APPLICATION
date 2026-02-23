# Women Safety EPS Backend

Backend API service for the EPS-based Women Safety Application.

## Features
- FastAPI REST API
- PostgreSQL database
- Web scraping (DuckDuckGo, Wikipedia, Crime datasets)
- DeepSeek-V3.2 integration for safety reasoning
- FAISS vector storage for embeddings

## Setup

### Prerequisites
- Python 3.10+
- PostgreSQL

### Installation

```bash
# Create virtual environment
python -m venv venv
source venv/bin/activate  # On Windows: venv\Scripts\activate

# Install dependencies
pip install -r requirements.txt

# Set environment variables
cp .env.example .env
# Edit .env with your configurations

# Run migrations
alembic upgrade head

# Start server
uvicorn app.main:app --reload
```

## Deployment on Render

1. Create new Web Service on Render
2. Connect your GitHub repository
3. Set environment variables in Render dashboard
4. Deploy

## API Endpoints

- `POST /api/v1/analyze-route` - Analyze route segments
- `POST /api/v1/get-cached-analysis` - Get cached results
- `POST /api/v1/submit-local-summary` - Submit local AI summary
- `GET /api/v1/health` - Health check
