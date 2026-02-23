from pydantic_settings import BaseSettings
from typing import Union

class Settings(BaseSettings):
    APP_NAME: str = "Women Safety EPS Backend"
    DEBUG: bool = True
    API_VERSION: str = "v1"
    
    # Database
    DATABASE_URL: str = "sqlite:///./women_safety.db"
    
    # NVIDIA API
    NVIDIA_API_KEY: str
    NVIDIA_BASE_URL: str = "https://integrate.api.nvidia.com/v1"
    
    # CORS
    ALLOWED_ORIGINS: str = "*"
    
    # Cache Settings
    CACHE_EXPIRY_HOURS: int = 24
    MAX_SEARCH_RESULTS: int = 10
    
    class Config:
        env_file = ".env"
        case_sensitive = True
        
    @property
    def cors_origins(self):
        if self.ALLOWED_ORIGINS == "*":
            return ["*"]
        return [origin.strip() for origin in self.ALLOWED_ORIGINS.split(",")]

settings = Settings()
