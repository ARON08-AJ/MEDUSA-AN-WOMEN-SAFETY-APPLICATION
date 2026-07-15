package com.womensafety.eps.ui

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.*
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.snackbar.Snackbar
import android.widget.ArrayAdapter
import com.womensafety.eps.R
import com.womensafety.eps.data.model.SafetyStatus
import com.womensafety.eps.data.remote.ApiClient
import com.womensafety.eps.data.remote.GeocodeResult
import com.womensafety.eps.data.remote.NominatimSearchResult
import com.womensafety.eps.databinding.ActivityMainBinding
import com.womensafety.eps.databinding.DialogAuthBinding
import com.womensafety.eps.databinding.DialogRoutePickerBinding
import com.womensafety.eps.repository.AuthRepository
import com.womensafety.eps.service.LocationTrackingService
import com.womensafety.eps.util.applySystemBarInsets
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

class MainActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var binding: ActivityMainBinding
    private lateinit var googleMap: GoogleMap
    private val viewModel: MainViewModel by viewModels {
        MainViewModelFactory(application)
    }

    // Auth
    private lateinit var authRepository: AuthRepository
    private var isGuestMode: Boolean = false

    // Map state
    private val segmentPolylines = mutableMapOf<String, Polyline>()
    private var routePolyline: Polyline? = null
    private var originMarker: Marker? = null
    private var destMarker: Marker? = null
    private var originLatLng: LatLng? = null
    private var destLatLng: LatLng? = null
    private var originPlaceName: String = ""
    private var destinationPlaceName: String = ""
    private var routeAnalyzed: Boolean = false

    // All fetched routes for picker
    private var allRoutes: List<RouteInfo> = emptyList()

    private var originSearchResults: List<GeocodeResult> = emptyList()
    private var destinationSearchResults: List<GeocodeResult> = emptyList()
    private var originSearchJob: Job? = null
    private var destinationSearchJob: Job? = null
    private var suppressSearchUpdates: Boolean = false
    private lateinit var originSuggestionsAdapter: ArrayAdapter<String>
    private lateinit var destinationSuggestionsAdapter: ArrayAdapter<String>

    private val locationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            enableMyLocation()
        } else {
            Snackbar.make(
                binding.root,
                "Location permission required for safety monitoring",
                Snackbar.LENGTH_LONG
            ).show()
        }
    }

    private val notificationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // The app can still operate if notifications are denied, but SOS/Journey alerts are clearer when allowed.
    }

    // ─────────────────────────────────────────────────────
    // Lifecycle
    // ─────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setOnExitAnimationListener { splashScreenView ->
            val iconView = splashScreenView.iconView
            val fadeOut = ObjectAnimator.ofFloat(splashScreenView.view, View.ALPHA, 1f, 0f)
            val scaleX = ObjectAnimator.ofFloat(iconView, View.SCALE_X, 1f, 1.08f)
            val scaleY = ObjectAnimator.ofFloat(iconView, View.SCALE_Y, 1f, 1.08f)
            AnimatorSet().apply {
                duration = 550L
                playTogether(fadeOut, scaleX, scaleY)
                doOnEnd { splashScreenView.remove() }
                start()
            }
        }
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Apply status-bar top inset only to the header row inside the top card.
        // Apply nav-bar bottom inset as extra bottom padding inside the bottom sheet.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // Header padding = status bar height + 14dp original top padding
            val topPad = bars.top + (14 * resources.displayMetrics.density).toInt()
            binding.layoutHeader.setPadding(
                binding.layoutHeader.paddingLeft,
                topPad,
                binding.layoutHeader.paddingRight,
                binding.layoutHeader.paddingBottom
            )
            // Bottom sheet extra padding = nav bar height
            val bs = binding.panelBottomSheet
            val innerLayout = bs.getChildAt(0) as? android.view.ViewGroup
            innerLayout?.setPadding(
                innerLayout.paddingLeft,
                innerLayout.paddingTop,
                innerLayout.paddingRight,
                bars.bottom + resources.getDimensionPixelOffset(R.dimen.bottom_sheet_extra_padding)
            )
            insets
        }

        authRepository = AuthRepository(this)

        // Check auth first (standalone mode validates local session state).
        lifecycleScope.launch {
            if (authRepository.isAuthenticated()) {
                authRepository.getCurrentUser().fold(
                    onSuccess = { user -> onAuthSuccess(user.username) },
                    onFailure = { showAuthDialog() }
                )
            } else {
                showAuthDialog()
            }
        }

        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.map) as SupportMapFragment
        mapFragment.getMapAsync(this)

        setupSearchBar()
        setupUI()
        observeViewModel()
    }

    // ─────────────────────────────────────────────────────
    // Auth Dialog
    // ─────────────────────────────────────────────────────

    private fun showAuthDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_auth, null)
        val authBinding = DialogAuthBinding.bind(dialogView)

        val dialog = AlertDialog.Builder(this, R.style.Theme_WomenSafetyEPS)
            .setView(dialogView)
            .setCancelable(false)
            .create()

        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_UP) {
                dialog.dismiss()
                finish()
                true
            } else {
                false
            }
        }

        fun switchTab(toLogin: Boolean) {
            authBinding.layoutLoginForm.visibility = if (toLogin) View.VISIBLE else View.GONE
            authBinding.layoutRegisterForm.visibility = if (toLogin) View.GONE else View.VISIBLE
            authBinding.tvAuthError.visibility = View.GONE
            authBinding.tvAuthError.text = ""
        }

        authBinding.btnTabLogin.setOnClickListener { switchTab(true) }
        authBinding.btnTabRegister.setOnClickListener { switchTab(false) }

        authBinding.btnLoginSubmit.setOnClickListener {
            val username = authBinding.etLoginUsername.text?.toString()?.trim() ?: ""
            val password = authBinding.etLoginPassword.text?.toString()?.trim() ?: ""
            if (username.isEmpty() || password.isEmpty()) {
                authBinding.tvAuthError.text = "Please enter username and password"
                authBinding.tvAuthError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            authBinding.btnLoginSubmit.isEnabled = false
            authBinding.btnLoginSubmit.text = "Signing in..."
            lifecycleScope.launch {
                val result = authRepository.login(username, password)
                result.fold(
                    onSuccess = { authData ->
                        dialog.dismiss()
                        onAuthSuccess(authData.username)
                    },
                    onFailure = { e ->
                        authBinding.tvAuthError.text = e.message ?: "Login failed"
                        authBinding.tvAuthError.visibility = View.VISIBLE
                        authBinding.btnLoginSubmit.isEnabled = true
                        authBinding.btnLoginSubmit.text = "Sign In"
                    }
                )
            }
        }

        authBinding.btnRegisterSubmit.setOnClickListener {
            val username = authBinding.etRegUsername.text?.toString()?.trim() ?: ""
            val area = authBinding.etRegArea.text?.toString()?.trim().orEmpty()
            val password = authBinding.etRegPassword.text?.toString()?.trim() ?: ""
            val confirm = authBinding.etRegConfirm.text?.toString()?.trim() ?: ""
            if (username.length < 3) {
                authBinding.tvAuthError.text = "Username must be at least 3 characters"
                authBinding.tvAuthError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            if (password.length < 6) {
                authBinding.tvAuthError.text = "Password must be at least 6 characters"
                authBinding.tvAuthError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            if (password != confirm) {
                authBinding.tvAuthError.text = "Passwords do not match"
                authBinding.tvAuthError.visibility = View.VISIBLE
                return@setOnClickListener
            }
            authBinding.btnRegisterSubmit.isEnabled = false
            authBinding.btnRegisterSubmit.text = "Creating account..."
            lifecycleScope.launch {
                val result = authRepository.register(username, password, area.takeIf { it.isNotBlank() })
                result.fold(
                    onSuccess = { authData ->
                        dialog.dismiss()
                        onAuthSuccess(authData.username)
                    },
                    onFailure = { e ->
                        authBinding.tvAuthError.text = e.message ?: "Registration failed"
                        authBinding.tvAuthError.visibility = View.VISIBLE
                        authBinding.btnRegisterSubmit.isEnabled = true
                        authBinding.btnRegisterSubmit.text = "Create Account"
                    }
                )
            }
        }

        authBinding.btnGuestMode.setOnClickListener {
            dialog.dismiss()
            enterGuestMode()
        }

        dialog.show()
    }

    private fun enterGuestMode() {
        isGuestMode = true
        updateSessionUi(status = "Demo mode - local-only data", signOutText = "Exit")
        viewModel.reloadContacts()
        invalidateOptionsMenu()
        Snackbar.make(
            binding.root,
            "Demo mode active. You can explore the UI with local data.",
            Snackbar.LENGTH_LONG
        ).show()
    }

    private fun onAuthSuccess(username: String) {
        isGuestMode = false
        updateSessionUi(
            status = "Signed in as ${if (username.isBlank()) "Guest" else username} - stored on this device",
            signOutText = "Sign Out"
        )
        // Load contacts (local-first in standalone mode).
        viewModel.reloadContacts()
        invalidateOptionsMenu()
    }

    private fun updateSessionUi(status: String, signOutText: String) {
        binding.tvSessionStatus.text = status
        binding.btnContacts.visibility = View.VISIBLE
        binding.btnSignOut.visibility = View.VISIBLE
        binding.btnSignOut.text = signOutText
    }

    private fun returnToAuth() {
        lifecycleScope.launch {
            if (isGuestMode) {
                isGuestMode = false
            } else {
                authRepository.logout()
            }
            binding.tvSessionStatus.text = "Local-only safety mode"
            binding.btnContacts.visibility = View.GONE
            binding.btnSignOut.visibility = View.GONE
            invalidateOptionsMenu()
            showAuthDialog()
        }
    }

    // ─────────────────────────────────────────────────────
    // Options Menu (Contacts + Logout)
    // ─────────────────────────────────────────────────────

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        val canUseApp = authRepository.isAuthenticated() || isGuestMode
        menu.findItem(R.id.action_contacts)?.isVisible = canUseApp
        menu.findItem(R.id.action_logout)?.isVisible = canUseApp
        menu.findItem(R.id.action_logout)?.title = if (isGuestMode) "Exit Demo" else "Sign Out"
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_contacts -> {
                startActivity(Intent(this, EmergencyContactsActivity::class.java))
                true
            }
            R.id.action_logout -> {
                returnToAuth()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    // ─────────────────────────────────────────────────────
    // Map
    // ─────────────────────────────────────────────────────

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        googleMap.uiSettings.apply {
            isZoomControlsEnabled = true
            isMyLocationButtonEnabled = true
            isCompassEnabled = true
            isZoomGesturesEnabled = true
            isScrollGesturesEnabled = true
            isTiltGesturesEnabled = true
            isRotateGesturesEnabled = true
        }
        // Dark map style
        try {
            googleMap.setMapStyle(
                com.google.android.gms.maps.model.MapStyleOptions.loadRawResourceStyle(
                    this, R.raw.map_style_dark
                )
            )
        } catch (_: Exception) {}

                originLatLng?.let { latLng ->
                    if (originMarker == null) {
                        originMarker = googleMap.addMarker(
                            MarkerOptions()
                                .position(latLng)
                                .title(originPlaceName.ifBlank { "Start" })
                                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
                        )
                    }
                }
                destLatLng?.let { latLng ->
                    if (destMarker == null) {
                        destMarker = googleMap.addMarker(
                            MarkerOptions()
                                .position(latLng)
                                .title(destinationPlaceName.ifBlank { "Destination" })
                                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
                        )
                    }
                }

        checkLocationPermission()
        binding.root.post { updateMapPadding() }

        // Tap map → set origin then destination
        googleMap.setOnMapClickListener { latLng ->
            lifecycleScope.launch {
                if (originLatLng == null) {
                    selectOriginLocation(
                        GeocodeResult(
                            name = formatLatLngLabel(latLng),
                            region = null,
                            lat = latLng.latitude,
                            lng = latLng.longitude,
                            displayName = null
                        )
                    )
                } else if (destLatLng == null) {
                    selectDestinationLocation(
                        GeocodeResult(
                            name = formatLatLngLabel(latLng),
                            region = null,
                            lat = latLng.latitude,
                            lng = latLng.longitude,
                            displayName = null
                        )
                    )
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────
    // UI Setup
    // ─────────────────────────────────────────────────────

    private fun setupUI() {
        binding.btnContacts.visibility = View.GONE
        binding.btnSignOut.visibility = View.GONE
        binding.btnContacts.setOnClickListener {
            startActivity(Intent(this, EmergencyContactsActivity::class.java))
        }
        binding.btnSignOut.setOnClickListener { returnToAuth() }
        binding.fabSOS.setOnClickListener {
            requestNotificationPermissionIfNeeded()
            triggerSOS("Current location", "UNKNOWN", "manual")
        }

        binding.btnAnalyzeRoute.text = "Analyze Safety"
        binding.btnAnalyzeRoute.isEnabled = false
        binding.btnAnalyzeRoute.setOnClickListener {
            if (routePolyline == null) {
                Toast.makeText(this, "Find a route first", Toast.LENGTH_SHORT).show()
            } else {
                analyzeSelectedRoute()
            }
        }

        binding.btnFindRoute.setOnClickListener {
            lifecycleScope.launch {
                resolveRouteFromSearchInputs()
            }
        }

        binding.btnStartJourney.setOnClickListener {
            lifecycleScope.launch {
                if (!routeAnalyzed) {
                    Toast.makeText(this@MainActivity, "Analyze the route first", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                if (viewModel.startJourney()) {
                    requestNotificationPermissionIfNeeded()
                    val startIntent = Intent(this@MainActivity, LocationTrackingService::class.java).apply {
                        action = LocationTrackingService.ACTION_START_TRACKING
                    }
                    ContextCompat.startForegroundService(this@MainActivity, startIntent)
                    binding.btnStartJourney.isEnabled = false
                    binding.btnStopJourney.isEnabled = true
                    binding.tvJourneyStatus.text = "Journey active — staying safe!"
                }
            }
        }

        binding.btnStopJourney.setOnClickListener {
            lifecycleScope.launch {
                viewModel.stopJourney()
                val stopIntent = Intent(this@MainActivity, LocationTrackingService::class.java).apply {
                    action = LocationTrackingService.ACTION_STOP_TRACKING
                }
                startService(stopIntent)
                binding.btnStartJourney.isEnabled = routeAnalyzed
                binding.btnStopJourney.isEnabled = false
                binding.tvJourneyStatus.text = "Journey ended"
            }
        }

        binding.btnStartJourney.isEnabled = false
        binding.btnStopJourney.isEnabled = false
        binding.tvJourneyStatus.text = "Search origin and destination to begin"
        setupBottomSheet()
    }

    private fun setupBottomSheet() {
        val behavior = BottomSheetBehavior.from(binding.panelBottomSheet)
        behavior.isHideable = false
        behavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                updateMapPadding()
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) {
                updateMapPadding()
            }
        })

        binding.root.doOnLayout { updateMapPadding() }
    }

    private fun updateMapPadding() {
        if (!::googleMap.isInitialized) return
        val extra = (12 * resources.displayMetrics.density).toInt()
        val top = binding.cardRouteSearch.height + extra + binding.root.paddingTop
        val bottom = (binding.root.height - binding.panelBottomSheet.top) + extra + binding.root.paddingBottom
        googleMap.setPadding(0, top, 0, bottom)
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            viewModel.segments.collect { segments ->
                if (!::googleMap.isInitialized) return@collect
                redrawSegmentPolylines(segments)
            }
        }
        lifecycleScope.launch {
            viewModel.journeyState.collect { state ->
                if (state?.isActive == true) {
                    val totalSegments = viewModel.segments.value.size
                    val currentStep = if (totalSegments > 0) state.currentSegmentIndex + 1 else state.currentSegmentIndex
                    binding.tvJourneyStatus.text =
                        if (totalSegments > 0) "Checkpoint $currentStep/$totalSegments" else "Journey active"
                    binding.btnStartJourney.isEnabled = false
                    binding.btnStopJourney.isEnabled = true
                } else if (routePolyline != null) {
                    binding.btnStartJourney.isEnabled = routeAnalyzed
                    binding.btnStopJourney.isEnabled = false
                }
            }
        }
        lifecycleScope.launch {
            viewModel.isOfflineMode.collect { isOffline ->
                binding.tvOfflineIndicator.visibility = if (isOffline) View.VISIBLE else View.GONE
            }
        }
        lifecycleScope.launch {
            viewModel.safetyAlert.collect { segment ->
                Snackbar.make(
                    binding.root,
                    "⚠️ Unsafe area: ${segment.roadName}",
                    Snackbar.LENGTH_LONG
                ).setAction("SOS") {
                    triggerSOS(segment.roadName, segment.safetyStatus.name)
                }.show()
            }
        }
    }

    private fun setupSearchBar() {
        originSuggestionsAdapter = ArrayAdapter(this, R.layout.dropdown_place_item, mutableListOf())
        destinationSuggestionsAdapter = ArrayAdapter(this, R.layout.dropdown_place_item, mutableListOf())
        originSuggestionsAdapter.setDropDownViewResource(R.layout.dropdown_place_item)
        destinationSuggestionsAdapter.setDropDownViewResource(R.layout.dropdown_place_item)

        binding.etOriginSearch.setAdapter(originSuggestionsAdapter)
        binding.etDestinationSearch.setAdapter(destinationSuggestionsAdapter)
        binding.etOriginSearch.threshold = 1
        binding.etDestinationSearch.threshold = 1

        binding.etOriginSearch.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && originSuggestionsAdapter.count > 0) {
                binding.etOriginSearch.showDropDown()
            }
        }
        binding.etDestinationSearch.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && destinationSuggestionsAdapter.count > 0) {
                binding.etDestinationSearch.showDropDown()
            }
        }

        binding.etOriginSearch.setOnClickListener {
            if (originSuggestionsAdapter.count > 0) {
                binding.etOriginSearch.showDropDown()
            }
        }
        binding.etDestinationSearch.setOnClickListener {
            if (destinationSuggestionsAdapter.count > 0) {
                binding.etDestinationSearch.showDropDown()
            }
        }

        binding.etOriginSearch.doAfterTextChanged { text ->
            if (!suppressSearchUpdates) {
                handleSearchTextChanged(isOrigin = true, text = text?.toString().orEmpty())
            }
        }

        binding.etDestinationSearch.doAfterTextChanged { text ->
            if (!suppressSearchUpdates) {
                handleSearchTextChanged(isOrigin = false, text = text?.toString().orEmpty())
            }
        }

        binding.etOriginSearch.setOnItemClickListener { _, _, position, _ ->
            originSearchResults.getOrNull(position)?.let {
                selectOriginLocation(it)
                googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lng), 13f))
            }
        }

        binding.etDestinationSearch.setOnItemClickListener { _, _, position, _ ->
            destinationSearchResults.getOrNull(position)?.let {
                selectDestinationLocation(it)
                googleMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lng), 13f))
            }
        }

        binding.etOriginSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_NEXT || actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEARCH) {
                binding.etDestinationSearch.requestFocus()
                true
            } else {
                false
            }
        }

        binding.etDestinationSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                lifecycleScope.launch {
                    resolveRouteFromSearchInputs()
                }
                true
            } else {
                false
            }
        }
    }

    private fun handleSearchTextChanged(isOrigin: Boolean, text: String) {
        if (text.isBlank()) {
            if (isOrigin) {
                clearOriginSelection()
            } else {
                clearDestinationSelection()
            }
            return
        }

        if (text.length < 2) {
            if (isOrigin) {
                originSearchResults = emptyList()
                updateSuggestions(originSuggestionsAdapter, emptyList())
            } else {
                destinationSearchResults = emptyList()
                updateSuggestions(destinationSuggestionsAdapter, emptyList())
            }
            return
        }

        if (isOrigin) {
            originSearchJob?.cancel()
            originSearchJob = lifecycleScope.launch {
                delay(300)
                val results = searchPlaces(text)
                originSearchResults = results
                updateSuggestions(originSuggestionsAdapter, results)
            }
        } else {
            destinationSearchJob?.cancel()
            destinationSearchJob = lifecycleScope.launch {
                delay(300)
                val results = searchPlaces(text)
                destinationSearchResults = results
                updateSuggestions(destinationSuggestionsAdapter, results)
            }
        }
    }

    private suspend fun searchPlaces(query: String): List<GeocodeResult> {
        return runCatching {
            val response = ApiClient.geocodeApiService.searchPlaces(
                userAgent = "WomenSafetyEPS/1.0 (native Android)",
                query = query,
                limit = 5
            )
            if (response.isSuccessful) {
                response.body().orEmpty().mapNotNull { it.toGeocodeResult(query) }
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
    }

    private fun updateSuggestions(adapter: ArrayAdapter<String>, results: List<GeocodeResult>) {
        val labels = results.map { placeLabel(it) }
        adapter.clear()
        adapter.addAll(labels)
        adapter.notifyDataSetChanged()
        if (results.isNotEmpty()) {
            if (adapter === originSuggestionsAdapter && binding.etOriginSearch.hasFocus()) {
                binding.etOriginSearch.post { binding.etOriginSearch.showDropDown() }
            } else if (adapter === destinationSuggestionsAdapter && binding.etDestinationSearch.hasFocus()) {
                binding.etDestinationSearch.post { binding.etDestinationSearch.showDropDown() }
            }
        }
    }

    private suspend fun resolveRouteFromSearchInputs() {
        val origin = resolveSelectionFromInput(
            isOrigin = true,
            currentValue = originLatLng,
            query = binding.etOriginSearch.text?.toString().orEmpty()
        )
        val destination = resolveSelectionFromInput(
            isOrigin = false,
            currentValue = destLatLng,
            query = binding.etDestinationSearch.text?.toString().orEmpty()
        )

        if (origin == null || destination == null) {
            Toast.makeText(this, "Search both start and destination first", Toast.LENGTH_SHORT).show()
            return
        }

        fetchRoutesAndPick(origin, destination)
    }

    private suspend fun resolveSelectionFromInput(
        isOrigin: Boolean,
        currentValue: LatLng?,
        query: String
    ): LatLng? {
        val trimmed = query.trim()
        val selectedLabel = if (isOrigin) originPlaceName else destinationPlaceName
        if (currentValue != null && trimmed.isNotBlank() && trimmed.equals(selectedLabel, ignoreCase = true)) {
            return currentValue
        }

        if (trimmed.isBlank()) return currentValue

        if (currentValue != null && trimmed.equals(formatLatLngLabel(currentValue), ignoreCase = true)) {
            return currentValue
        }

        val coords = parseCoords(trimmed)
        if (coords != null) {
            val result = GeocodeResult(
                name = formatLatLngLabel(coords),
                region = null,
                lat = coords.latitude,
                lng = coords.longitude,
                displayName = trimmed
            )
            if (isOrigin) {
                selectOriginLocation(result)
            } else {
                selectDestinationLocation(result)
            }
            return coords
        }

        val results = searchPlaces(trimmed)
        val result = results.firstOrNull() ?: return null
        if (isOrigin) {
            selectOriginLocation(result)
        } else {
            selectDestinationLocation(result)
        }
        return LatLng(result.lat, result.lng)
    }

    private fun selectOriginLocation(result: GeocodeResult) {
        val latLng = LatLng(result.lat, result.lng)
        originLatLng = latLng
        originPlaceName = placeLabel(result)
        originMarker?.remove()
        if (::googleMap.isInitialized) {
            originMarker = googleMap.addMarker(
                MarkerOptions()
                    .position(latLng)
                    .title(originPlaceName.ifBlank { "Start" })
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
            )
        }
        suppressSearchUpdates = true
        binding.etOriginSearch.setText(originPlaceName.ifBlank { formatLatLngLabel(latLng) }, false)
        suppressSearchUpdates = false
        clearRoutePreview()
        updateRoutePrompt()
    }

    private fun selectDestinationLocation(result: GeocodeResult) {
        val latLng = LatLng(result.lat, result.lng)
        destLatLng = latLng
        destinationPlaceName = placeLabel(result)
        destMarker?.remove()
        if (::googleMap.isInitialized) {
            destMarker = googleMap.addMarker(
                MarkerOptions()
                    .position(latLng)
                    .title(destinationPlaceName.ifBlank { "Destination" })
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
            )
        }
        suppressSearchUpdates = true
        binding.etDestinationSearch.setText(destinationPlaceName.ifBlank { formatLatLngLabel(latLng) }, false)
        suppressSearchUpdates = false
        clearRoutePreview()
        updateRoutePrompt()
    }

    private fun clearOriginSelection() {
        originSearchJob?.cancel()
        originSearchResults = emptyList()
        originSuggestionsAdapter.clear()
        originSuggestionsAdapter.notifyDataSetChanged()
        originMarker?.remove()
        originMarker = null
        originLatLng = null
        originPlaceName = ""
        clearRoutePreview()
        updateRoutePrompt()
    }

    private fun clearDestinationSelection() {
        destinationSearchJob?.cancel()
        destinationSearchResults = emptyList()
        destinationSuggestionsAdapter.clear()
        destinationSuggestionsAdapter.notifyDataSetChanged()
        destMarker?.remove()
        destMarker = null
        destLatLng = null
        destinationPlaceName = ""
        clearRoutePreview()
        updateRoutePrompt()
    }

    private fun clearRoutePreview() {
        routePolyline?.remove()
        routePolyline = null
        segmentPolylines.values.forEach { it.remove() }
        segmentPolylines.clear()
        routeAnalyzed = false
        binding.btnAnalyzeRoute.text = "Analyze Safety"
        binding.btnAnalyzeRoute.isEnabled = false
        binding.btnStartJourney.isEnabled = false
        binding.btnStopJourney.isEnabled = false
        binding.progressBar.visibility = View.GONE
    }

    private fun updateRoutePrompt() {
        binding.tvJourneyStatus.text = when {
            originLatLng != null && destLatLng != null -> "Places selected. Tap Find Route."
            originLatLng != null -> "Origin selected. Search or tap a destination."
            destLatLng != null -> "Destination selected. Search or tap a start point."
            else -> "Search origin and destination to begin"
        }
    }

    private fun placeLabel(result: GeocodeResult): String {
        return if (result.region.isNullOrBlank()) {
            result.name
        } else {
            "${result.name}, ${result.region}"
        }
    }

    private fun NominatimSearchResult.toGeocodeResult(fallbackName: String): GeocodeResult? {
        val latitude = lat?.toDoubleOrNull() ?: return null
        val longitude = lon?.toDoubleOrNull() ?: return null
        val displayParts = displayName
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()

        val primaryName = name?.takeIf { it.isNotBlank() }
            ?: displayParts.firstOrNull()
            ?: fallbackName
        val region = displayParts.drop(1).take(2).joinToString(", ")
            .ifBlank {
                listOfNotNull(
                    address?.suburb,
                    address?.city ?: address?.town ?: address?.village,
                    address?.state
                ).distinct().joinToString(", ")
            }
            .ifBlank { null }

        return GeocodeResult(
            name = primaryName,
            region = region,
            lat = latitude,
            lng = longitude,
            displayName = displayName
        )
    }

    private fun formatLatLngLabel(latLng: LatLng): String {
        return String.format(Locale.US, "%.5f, %.5f", latLng.latitude, latLng.longitude)
    }

    private fun parseCoords(text: String): LatLng? {
        val parts = text.split(',').map { it.trim() }
        if (parts.size != 2) return null

        val latitude = parts[0].toDoubleOrNull() ?: return null
        val longitude = parts[1].toDoubleOrNull() ?: return null
        return LatLng(latitude, longitude)
    }

    // ─────────────────────────────────────────────────────
    // Route Fetch + Picker
    // ─────────────────────────────────────────────────────

    private fun fetchRoutesAndPick(origin: LatLng, dest: LatLng) {
        binding.progressBar.visibility = View.VISIBLE
        binding.tvJourneyStatus.text = if (originPlaceName.isNotBlank() || destinationPlaceName.isNotBlank()) {
            "Finding routes for ${originPlaceName.ifBlank { "your start" }} → ${destinationPlaceName.ifBlank { "your destination" }}…"
        } else {
            "Fetching routes…"
        }

        lifecycleScope.launch {
            try {
                val apiKey = getOrsApiKey().trim()
                if (apiKey.isBlank()) {
                    useFallbackRoute(origin, dest, "OpenRouteService key missing")
                    return@launch
                }

                val response = ApiClient.directionsApiService.getDirections(
                    apiKey = apiKey,
                    start = "${origin.longitude},${origin.latitude}",
                    end = "${dest.longitude},${dest.latitude}",
                    alternatives = true
                )
                binding.progressBar.visibility = View.GONE

                if (!response.isSuccessful || response.body() == null) {
                    useFallbackRoute(origin, dest, "Route service unavailable")
                    return@launch
                }

                val body = response.body()!!
                val features = body.features

                if (features.isEmpty()) {
                    useFallbackRoute(origin, dest, "No remote routes found")
                    return@launch
                }

                allRoutes = features.mapIndexed { idx, feature ->
                    val coords = feature.geometry.coordinates
                    val dist = feature.properties.summary?.distance ?: 0.0
                    val dur = feature.properties.summary?.duration ?: 0.0
                    RouteInfo(
                        index = idx,
                        label = if (idx == 0) "Route A (Primary)" else "Route B (Alternative)",
                        distanceKm = dist / 1000.0,
                        durationMin = dur / 60.0,
                        latLngs = coords.map { c -> LatLng(c[1], c[0]) }
                    )
                }

                if (allRoutes.size > 1) {
                    showRoutePicker(allRoutes)
                } else {
                    selectRoute(allRoutes[0])
                }
            } catch (e: Exception) {
                binding.progressBar.visibility = View.GONE
                useFallbackRoute(origin, dest, e.message ?: "Directions backend failed")
            }
        }
    }

    private fun useFallbackRoute(origin: LatLng, dest: LatLng, reason: String) {
        allRoutes = listOf(buildFallbackRoute(origin, dest))
        binding.progressBar.visibility = View.GONE
        binding.tvJourneyStatus.text = "$reason. Using local route analysis."
        selectRoute(allRoutes.first())
    }

    private fun showRoutePicker(routes: List<RouteInfo>) {
        val sheet = BottomSheetDialog(this)
        val pickerBinding = DialogRoutePickerBinding.inflate(layoutInflater)
        sheet.setContentView(pickerBinding.root)

        val routeA = routes[0]
        val routeB = if (routes.size > 1) routes[1] else null

        pickerBinding.tvRouteADistance.text = "%.1f km".format(routeA.distanceKm)
        pickerBinding.tvRouteADuration.text = "%.0f min".format(routeA.durationMin)

        if (routeB != null) {
            pickerBinding.cardRouteB.visibility = View.VISIBLE
            pickerBinding.tvRouteBDistance.text = "%.1f km".format(routeB.distanceKm)
            pickerBinding.tvRouteBDuration.text = "%.0f min".format(routeB.durationMin)
        } else {
            pickerBinding.cardRouteB.visibility = View.GONE
        }

        pickerBinding.cardRouteA.setOnClickListener {
            sheet.dismiss()
            selectRoute(routeA)
        }
        pickerBinding.cardRouteB.setOnClickListener {
            sheet.dismiss()
            routeB?.let { selectRoute(it) }
        }
        pickerBinding.btnCancelRoutePicker.setOnClickListener { sheet.dismiss() }

        sheet.show()
    }

    private fun selectRoute(route: RouteInfo) {
        routeAnalyzed = false
        clearRoutePreview()
        routePolyline = googleMap.addPolyline(
            PolylineOptions()
                .addAll(route.latLngs)
                .color(0xFF8B5CF6.toInt())
                .width(8f)
        )
        if (route.latLngs.isNotEmpty()) {
            val bounds = route.latLngs.fold(LatLngBounds.builder()) { b, ll -> b.include(ll) }.build()
            googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120))
        }

        binding.btnAnalyzeRoute.isEnabled = false
        binding.btnAnalyzeRoute.text = "Preparing Route..."
        binding.btnStartJourney.isEnabled = false
        binding.btnStopJourney.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE
        binding.tvJourneyStatus.text = "Preparing safety checkpoints..."

        lifecycleScope.launch {
            try {
                viewModel.clearSegments()
                viewModel.createSegmentsFromRoute(route.latLngs, route.label)
                binding.progressBar.visibility = View.GONE
                binding.btnAnalyzeRoute.isEnabled = true
                binding.btnAnalyzeRoute.text = "Analyze Safety"
                binding.tvJourneyStatus.text =
                    "${route.label} | %.1f km | %.0f min | Tap Analyze Safety".format(route.distanceKm, route.durationMin)
            } catch (e: Exception) {
                binding.progressBar.visibility = View.GONE
                binding.btnAnalyzeRoute.isEnabled = true
                binding.btnAnalyzeRoute.text = "Analyze"
                binding.tvJourneyStatus.text = "Failed to prepare route checkpoints"
                Toast.makeText(this@MainActivity, "Unable to prepare route", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ─────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────

    private fun redrawSegmentPolylines(segments: List<com.womensafety.eps.data.model.RoadSegment>) {
        if (!::googleMap.isInitialized) return

        segmentPolylines.values.forEach { it.remove() }
        segmentPolylines.clear()
        segments.forEach { seg ->
            val color = when (seg.safetyStatus) {
                SafetyStatus.SAFE -> 0xFF4CAF50.toInt()
                SafetyStatus.CAUTION -> 0xFFFF9800.toInt()
                SafetyStatus.UNSAFE -> 0xFFF44336.toInt()
                else -> 0xFF9E9E9E.toInt()
            }
            val poly = googleMap.addPolyline(
                PolylineOptions()
                    .add(LatLng(seg.startLat, seg.startLng), LatLng(seg.endLat, seg.endLng))
                    .color(color)
                    .width(10f)
            )
            segmentPolylines[seg.segmentId] = poly
        }
    }

    private fun clearRoute() {
        routePolyline?.remove()
        routePolyline = null
        segmentPolylines.values.forEach { it.remove() }
        segmentPolylines.clear()
        originMarker?.remove(); originMarker = null
        destMarker?.remove(); destMarker = null
        originLatLng = null; destLatLng = null
        routeAnalyzed = false
        binding.btnAnalyzeRoute.text = "Analyze"
        binding.btnAnalyzeRoute.isEnabled = true
        binding.btnStartJourney.isEnabled = false
        binding.btnStopJourney.isEnabled = false
        binding.progressBar.visibility = View.GONE
        binding.tvJourneyStatus.text = "Tap map to set origin"
    }

    private fun analyzeSelectedRoute() {
        if (viewModel.segments.value.isEmpty()) {
            Toast.makeText(this, "Route checkpoints are still preparing", Toast.LENGTH_SHORT).show()
            return
        }

        binding.progressBar.visibility = View.VISIBLE
        binding.btnAnalyzeRoute.isEnabled = false
        binding.tvJourneyStatus.text = "Analyzing route safety..."

        lifecycleScope.launch {
            val success = try {
                viewModel.analyzeRoute()
            } catch (_: Exception) {
                false
            }

            binding.progressBar.visibility = View.GONE
            binding.btnAnalyzeRoute.isEnabled = true

            if (success) {
                routeAnalyzed = true
                binding.btnAnalyzeRoute.text = "Re-analyze Safety"
                binding.btnStartJourney.isEnabled = true
                binding.tvJourneyStatus.text = "Safety analysis complete — start your journey"
            } else {
                routeAnalyzed = false
                binding.btnAnalyzeRoute.text = "Retry Analysis"
                binding.btnStartJourney.isEnabled = false
                binding.tvJourneyStatus.text = if (viewModel.isOfflineMode.value) {
                    "Offline mode active — cached safety data unavailable"
                } else {
                    "Analysis failed — please try again"
                }
            }
        }
    }

    private fun triggerSOS(segmentName: String, status: String, reason: String = "unsafe_no_ack") {
        val currentLocation = viewModel.currentLocation.value
        startActivity(
            Intent(this, SOSAlertActivity::class.java).apply {
                putExtra("segmentName", segmentName)
                putExtra("safetyStatus", status)
                putExtra("triggerReason", reason)
                putExtra("latitude", currentLocation?.latitude ?: 0.0)
                putExtra("longitude", currentLocation?.longitude ?: 0.0)
            }
        )
    }

    private fun enableMyLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            googleMap.isMyLocationEnabled = true
            viewModel.startLocationUpdates()
        }
    }

    private fun checkLocationPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            locationPermissionRequest.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        } else {
            enableMyLocation()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun getOrsApiKey(): String {
        val appInfo = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
        return appInfo.metaData?.getString("api.openrouteservice.org.API_KEY") ?: ""
    }

    private fun buildFallbackRoute(origin: LatLng, dest: LatLng): RouteInfo {
        val latDelta = dest.latitude - origin.latitude
        val lngDelta = dest.longitude - origin.longitude
        val midLat = origin.latitude + latDelta * 0.5
        val midLng = origin.longitude + lngDelta * 0.5
        val offsetScale = 0.08
        val fallbackMidpoint = LatLng(
            midLat + lngDelta * offsetScale,
            midLng - latDelta * offsetScale
        )

        val latLngs = listOf(origin, fallbackMidpoint, dest)
        val distanceKm = latLngs.zipWithNext().sumOf { (start, end) ->
            val results = FloatArray(1)
            Location.distanceBetween(
                start.latitude,
                start.longitude,
                end.latitude,
                end.longitude,
                results
            )
            results[0] / 1000.0
        }
        val durationMin = (distanceKm / 32.0) * 60.0

        return RouteInfo(
            index = 0,
            label = "Local fallback route",
            distanceKm = distanceKm,
            durationMin = durationMin,
            latLngs = latLngs
        )
    }
}

// ─────────────────────────────────────────────────────
// Data class for route info
// ─────────────────────────────────────────────────────
data class RouteInfo(
    val index: Int,
    val label: String,
    val distanceKm: Double,
    val durationMin: Double,
    val latLngs: List<LatLng>
)
