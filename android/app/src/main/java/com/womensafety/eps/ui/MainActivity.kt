package com.womensafety.eps.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.*
import com.google.android.material.snackbar.Snackbar
import com.womensafety.eps.R
import com.womensafety.eps.data.model.SafetyStatus
import com.womensafety.eps.databinding.ActivityMainBinding
import com.womensafety.eps.service.LocationTrackingService
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity(), OnMapReadyCallback {
    
    private lateinit var binding: ActivityMainBinding
    private lateinit var googleMap: GoogleMap
    private val viewModel: MainViewModel by viewModels {
        MainViewModelFactory(application)
    }
    
    private val segmentPolylines = mutableMapOf<String, Polyline>()
    
    private val locationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        when {
            permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true -> {
                enableMyLocation()
            }
            else -> {
                Snackbar.make(
                    binding.root,
                    "Location permission required for safety monitoring",
                    Snackbar.LENGTH_LONG
                ).show()
            }
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // Initialize map
        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.map) as SupportMapFragment
        mapFragment.getMapAsync(this)
        
        setupUI()
        observeViewModel()
    }
    
    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        googleMap.uiSettings.apply {
            isZoomControlsEnabled = true
            isMyLocationButtonEnabled = true
            isCompassEnabled = true
        }
        
        checkLocationPermission()
        
        // Set map click listener for route selection
        googleMap.setOnMapClickListener { latLng ->
            lifecycleScope.launch {
                binding.progressBar.visibility = android.view.View.VISIBLE
                
                val appInfo = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
                val apiKey = appInfo.metaData.getString("api.openrouteservice.org.API_KEY") ?: ""
                
                // Add a marker for the destination
                googleMap.addMarker(MarkerOptions().position(latLng).title("Destination"))
                
                val success = viewModel.generateRoute(latLng, apiKey)
                
                binding.progressBar.visibility = android.view.View.GONE
                
                if (success) {
                    Snackbar.make(binding.root, "Route generated. Tap 'Analyze Route'.", Snackbar.LENGTH_LONG).show()
                } else {
                    Snackbar.make(binding.root, "Failed to generate route.", Snackbar.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    private fun setupUI() {
        binding.apply {
            // Start Journey button
            btnStartJourney.setOnClickListener {
                startJourney()
            }
            
            // Stop Journey button
            btnStopJourney.setOnClickListener {
                stopJourney()
            }
            
            // Analyze Route button
            btnAnalyzeRoute.setOnClickListener {
                analyzeCurrentRoute()
            }
        }
    }
    
    private fun observeViewModel() {
        lifecycleScope.launch {
            // Observe segments
            viewModel.segments.collect { segments ->
                updateSegmentsOnMap(segments)
            }
        }
        
        lifecycleScope.launch {
            // Observe journey state
            viewModel.journeyState.collect { journey ->
                journey?.let {
                    binding.apply {
                        btnStartJourney.isEnabled = !it.isActive
                        btnStopJourney.isEnabled = it.isActive
                        tvJourneyStatus.text = if (it.isActive) {
                            "Journey Active - Segment ${it.currentSegmentIndex + 1}"
                        } else {
                            "No active journey"
                        }
                    }
                }
            }
        }
        
        lifecycleScope.launch {
            // Observe current location
            viewModel.currentLocation.collect { location ->
                location?.let {
                    val latLng = LatLng(it.latitude, it.longitude)
                    // Update camera if first location
                    if (viewModel.segments.value.isEmpty()) {
                        googleMap.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(latLng, 15f)
                        )
                    }
                }
            }
        }
        
        lifecycleScope.launch {
            // Observe offline mode
            viewModel.isOfflineMode.collect { isOffline ->
                binding.tvOfflineIndicator.visibility = if (isOffline) {
                    android.view.View.VISIBLE
                } else {
                    android.view.View.GONE
                }
            }
        }
        
        lifecycleScope.launch {
            // Observe safety alerts
            viewModel.safetyAlert.collect { segment ->
                if (segment.safetyStatus == SafetyStatus.UNSAFE) {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("UNSAFE ROUTE AHEAD")
                        .setMessage("Warning: You are approaching an unsafe segment: ${segment.roadName}.\n\nReason: ${segment.explanation}")
                        .setPositiveButton("Acknowledge") { dialog, _ -> dialog.dismiss() }
                        .setIcon(android.R.drawable.ic_dialog_alert)
                        .show()
                } else {
                    Snackbar.make(binding.root, "Caution: ${segment.roadName}", Snackbar.LENGTH_LONG)
                        .setBackgroundTint(ContextCompat.getColor(this@MainActivity, R.color.safety_caution))
                        .show()
                }
            }
        }
    }
    
    private fun updateSegmentsOnMap(segments: List<com.womensafety.eps.data.model.RoadSegment>) {
        // Clear existing polylines
        segmentPolylines.values.forEach { it.remove() }
        segmentPolylines.clear()
        
        // Draw new segments
        segments.forEach { segment ->
            val color = when (segment.safetyStatus) {
                SafetyStatus.SAFE -> ContextCompat.getColor(this, R.color.safety_safe)
                SafetyStatus.CAUTION -> ContextCompat.getColor(this, R.color.safety_caution)
                SafetyStatus.UNSAFE -> ContextCompat.getColor(this, R.color.safety_unsafe)
                SafetyStatus.UNKNOWN -> ContextCompat.getColor(this, R.color.safety_unknown)
            }
            
            val polyline = googleMap.addPolyline(
                PolylineOptions()
                    .add(segment.getStartLatLng(), segment.getEndLatLng())
                    .color(color)
                    .width(12f)
                    .clickable(true)
            )
            
            polyline.tag = segment.segmentId
            segmentPolylines[segment.segmentId] = polyline
        }
        
        // Fit camera to show all segments
        if (segments.isNotEmpty()) {
            val bounds = LatLngBounds.Builder()
            segments.forEach { segment ->
                bounds.include(segment.getStartLatLng())
                bounds.include(segment.getEndLatLng())
            }
            googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), 100))
        }
    }
    
    private fun checkLocationPermission() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            enableMyLocation()
        } else {
            locationPermissionRequest.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }
    
    private fun enableMyLocation() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            googleMap.isMyLocationEnabled = true
            viewModel.startLocationUpdates()
        }
    }
    
    private fun startJourney() {
        lifecycleScope.launch {
            val success = viewModel.startJourney()
            if (success) {
                // Start foreground service
                val intent = Intent(this@MainActivity, LocationTrackingService::class.java).apply {
                    action = LocationTrackingService.ACTION_START_TRACKING
                }
                ContextCompat.startForegroundService(this@MainActivity, intent)
                
                Snackbar.make(binding.root, "Journey started", Snackbar.LENGTH_SHORT).show()
            } else {
                Snackbar.make(
                    binding.root,
                    "Please create a route first",
                    Snackbar.LENGTH_SHORT
                ).show()
            }
        }
    }
    
    private fun stopJourney() {
        lifecycleScope.launch {
            viewModel.stopJourney()
            
            // Stop foreground service
            val intent = Intent(this@MainActivity, LocationTrackingService::class.java).apply {
                action = LocationTrackingService.ACTION_STOP_TRACKING
            }
            startService(intent)
            
            Snackbar.make(binding.root, "Journey ended", Snackbar.LENGTH_SHORT).show()
        }
    }
    
    private fun analyzeCurrentRoute() {
        lifecycleScope.launch {
            binding.progressBar.visibility = android.view.View.VISIBLE
            
            val success = viewModel.analyzeRoute()
            
            binding.progressBar.visibility = android.view.View.GONE
            
            if (success) {
                Snackbar.make(
                    binding.root,
                    "Route analyzed successfully",
                    Snackbar.LENGTH_SHORT
                ).show()
            } else {
                Snackbar.make(
                    binding.root,
                    "Analysis failed. Using offline mode.",
                    Snackbar.LENGTH_LONG
                ).show()
            }
        }
    }
}
