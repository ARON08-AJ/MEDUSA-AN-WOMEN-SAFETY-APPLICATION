from duckduckgo_search import DDGS
from bs4 import BeautifulSoup
import requests
from typing import List, Dict
from app.core.config import settings
import logging

logger = logging.getLogger(__name__)

class WebScraperService:
    """
    Free web scraping service using:
    - DuckDuckGo search
    - Wikipedia API
    - Public crime datasets
    """
    
    def __init__(self):
        self.max_results = settings.MAX_SEARCH_RESULTS
    
    async def fetch_all_sources(self, query: str, segment) -> List[Dict]:
        """
        Fetch safety-related information from all free sources
        """
        all_data = []
        
        # 1. DuckDuckGo search
        ddg_results = await self.search_duckduckgo(query)
        all_data.extend(ddg_results)
        
        # 2. Wikipedia search
        wiki_results = await self.search_wikipedia(query)
        all_data.extend(wiki_results)
        
        # 3. Location-specific search
        location_query = f"{segment.road_name} {segment.start_lat},{segment.start_lng} crime safety"
        location_results = await self.search_duckduckgo(location_query)
        all_data.extend(location_results)
        
        return all_data
    
    async def search_duckduckgo(self, query: str) -> List[Dict]:
        """
        Search using DuckDuckGo (100% free)
        """
        try:
            results = []
            
            with DDGS() as ddgs:
                search_results = ddgs.text(
                    query,
                    max_results=self.max_results
                )
                
                for result in search_results:
                    results.append({
                        "source": "duckduckgo",
                        "title": result.get("title", ""),
                        "url": result.get("href", ""),
                        "snippet": result.get("body", ""),
                        "content": result.get("body", "")
                    })
            
            logger.info(f"DuckDuckGo: Found {len(results)} results for '{query}'")
            return results
        
        except Exception as e:
            logger.error(f"DuckDuckGo search error: {str(e)}")
            return []
    
    async def search_wikipedia(self, query: str) -> List[Dict]:
        """
        Search Wikipedia using free API
        """
        try:
            results = []
            
            # Wikipedia search API
            search_url = "https://en.wikipedia.org/w/api.php"
            search_params = {
                "action": "query",
                "list": "search",
                "srsearch": query,
                "format": "json",
                "srlimit": 5
            }
            
            response = requests.get(search_url, params=search_params, timeout=10)
            data = response.json()
            
            if "query" in data and "search" in data["query"]:
                for item in data["query"]["search"]:
                    page_title = item["title"]
                    snippet = item["snippet"]
                    
                    # Get page content
                    content_params = {
                        "action": "query",
                        "titles": page_title,
                        "prop": "extracts",
                        "exintro": True,
                        "explaintext": True,
                        "format": "json"
                    }
                    
                    content_response = requests.get(search_url, params=content_params, timeout=10)
                    content_data = content_response.json()
                    
                    page_id = list(content_data["query"]["pages"].keys())[0]
                    extract = content_data["query"]["pages"][page_id].get("extract", "")
                    
                    results.append({
                        "source": "wikipedia",
                        "title": page_title,
                        "url": f"https://en.wikipedia.org/wiki/{page_title.replace(' ', '_')}",
                        "snippet": snippet,
                        "content": extract[:1000]  # First 1000 chars
                    })
            
            logger.info(f"Wikipedia: Found {len(results)} results for '{query}'")
            return results
        
        except Exception as e:
            logger.error(f"Wikipedia search error: {str(e)}")
            return []
    
    async def fetch_crime_data(self, lat: float, lng: float) -> List[Dict]:
        """
        Fetch from public crime datasets
        Note: This is a placeholder - implement based on available datasets
        Examples: data.gov, local police open data portals
        """
        try:
            results = []
            
            # TODO: Implement based on your region's open crime data API
            # Example for US: FBI Crime Data API, local police department APIs
            # Example for India: NCRB data, state police portals
            
            # Placeholder implementation
            logger.info(f"Crime data: Would fetch for location {lat},{lng}")
            
            return results
        
        except Exception as e:
            logger.error(f"Crime data fetch error: {str(e)}")
            return []
    
    def clean_html(self, html_text: str) -> str:
        """
        Clean HTML from text
        """
        soup = BeautifulSoup(html_text, "lxml")
        return soup.get_text(separator=" ", strip=True)
