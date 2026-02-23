package com.womensafety.eps.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.womensafety.eps.data.local.SafetyDatabase
import com.womensafety.eps.data.model.*
import com.womensafety.eps.repository.SafetyRepository
import com.womensafety.eps.service.LocationService
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

class MainViewModel(application: Application) : ViewModel() {
    
    private val database = SafetyDatabase.getDatabase(application)
    private val repository = SafetyRepository(
        application,
        database.roadSegmentDao(),
        database.safetyReportDao(),
        database.journeyStateDao()
    )
    private val locationService = LocationService(application)
    
    // UI State
    val segments: StateFlow<List<RoadSegment>> = repository.observeAllSegments()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    
    val journeyState: StateFlow<JourneyState?> = repository.observeActiveJourney()
        .stateIn(viewModelScope, SharingStarted.Lazily, null)
    
    private val _currentLocation = MutableStateFlow<LocationUpdate?>(null)
    val currentLocation: StateFlow<LocationUpdate?> = _currentLocation.asStateFlow()
    
    private val _isOfflineMode = MutableStateFlow(false)
    val isOfflineMode: StateFlow<Boolean> = _isOfflineMode.asStateFlow()
    
    private val _safetyAlert = MutableSharedFlow<RoadSegment>()
    val safetyAlert: SharedFlow<RoadSegment> = _safetyAlert.asSharedFlow()
    
    init {
        // Cleanup expired cache data on startup
        viewModelScope.launch {
            repository.cleanupExpiredData()
        }
    }
    
    fun startLocationUpdates() {
        viewModelScope.launch {
            locationService.getLocationUpdates().collect { location ->
                _currentLocation.value = location
                
                // Update journey progress if active
                journeyState.value?.let { journey ->
                    if (journey.isActive) {
                        updateJourneyProgress(journey, location)
                    }
                }
            }
        }
    }
    
    suspend fun startJourney(): Boolean {
        val currentSegments = segments.value
        
        if (currentSegments.isEmpty()) {
            return false
        }
        
        val journey = repository.startNewJourney(
            routeId = UUID.randomUUID().toString(),
            segments = currentSegments
        )
        
        return true
    }
    
    suspend fun stopJourney() {
        journeyState.value?.let { journey ->
            repository.endJourney(journey.journeyId)
        }
    }
    
    private suspend fun updateJourneyProgress(journey: JourneyState, location: LocationUpdate) {
        val currentSegments = segments.value
        if (currentSegments.isEmpty()) return
        
        val currentSegmentIndex = journey.currentSegmentIndex
        if (currentSegmentIndex >= currentSegments.size) return
        
        val currentSegment = currentSegments[currentSegmentIndex]
        val userLatLng = com.google.android.gms.maps.model.LatLng(location.latitude, location.longitude)
        
        // Check if user has completed current segment
        val distanceToEnd = locationService.calculateDistance(
            userLatLng,
            currentSegment.getEndLatLng()
        )
        
        if (distanceToEnd < 50f) { // Within 50 meters of segment end
            // Move to next segment
            val nextIndex = currentSegmentIndex + 1
            repository.updateJourneyProgress(
                journey.journeyId,
                nextIndex,
                location
            )
            
            // Check safety of next segment
            if (nextIndex < currentSegments.size) {
                val nextSegment = currentSegments[nextIndex]
                checkSegmentSafety(nextSegment)
            }
        } else {
            // Update current position
            repository.updateJourneyProgress(
                journey.journeyId,
                currentSegmentIndex,
                location
            )
        }
    }
    
    private suspend fun checkSegmentSafety(segment: RoadSegment) {
        when (segment.safetyStatus) {
            SafetyStatus.UNSAFE, SafetyStatus.CAUTION -> {
                _safetyAlert.emit(segment)
            }
            else -> {
                // Continue monitoring
            }
        }
    }
    
    suspend fun analyzeRoute(): Boolean {
        val currentSegments = segments.value
        if (currentSegments.isEmpty()) {
            return false
        }
        
        return try {
            val result = repository.analyzeRoute(currentSegments)
            
            if (result.isSuccess) {
                _isOfflineMode.value = false
                true
            } else {
                _isOfflineMode.value = true
                false
            }
        } catch (e: Exception) {
            _isOfflineMode.value = true
            false
        }
    }
    
    suspend fun generateRoute(destination: com.google.android.gms.maps.model.LatLng, apiKey: String): Boolean {
        val currentLoc = _currentLocation.value ?: return false
        val origin = com.google.android.gms.maps.model.LatLng(currentLoc.latitude, currentLoc.longitude)
        
        return try {
            val result = repository.generateDynamicRoute(origin, destination, apiKey)
            result.isSuccess
        } catch (e: Exception) {
            false
        }
    }
    

}

class MainViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MainViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
