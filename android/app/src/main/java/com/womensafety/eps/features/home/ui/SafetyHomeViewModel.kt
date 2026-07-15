package com.womensafety.eps.features.home.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.womensafety.eps.features.home.data.DefaultSafetyHomeRepository
import com.womensafety.eps.features.home.data.SafetyHomeRepository
import com.womensafety.eps.features.home.model.FeaturedSafetyStream
import com.womensafety.eps.features.home.model.SafetyCardItem
import com.womensafety.eps.features.home.model.SafetyHomeUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SafetyHomeViewModel(
    private val repository: SafetyHomeRepository
) : ViewModel() {

    constructor(application: Application) : this(DefaultSafetyHomeRepository(application))

    private val _uiState = MutableStateFlow(SafetyHomeUiState())
    val uiState: StateFlow<SafetyHomeUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = runCatching { repository.fetchHomeFeed() }

            result.onSuccess { feed ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        featured = feed.featured,
                        rails = feed.rails
                    )
                }
            }.onFailure {
                _uiState.update { current ->
                    current.copy(isLoading = false)
                }
            }
        }
    }

    fun selectCard(item: SafetyCardItem) {
        _uiState.update { state ->
            val currentFeatured = state.featured
            if (currentFeatured == null) {
                state
            } else {
                state.copy(
                    featured = FeaturedSafetyStream(
                        id = item.id,
                        title = item.title,
                        subtitle = item.subtitle,
                        description = currentFeatured.description,
                        previewUrl = currentFeatured.previewUrl,
                        badge = if (item.isLive) "Breaking" else "Read"
                    )
                )
            }
        }
    }

    companion object {
        fun Factory(application: Application): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(SafetyHomeViewModel::class.java)) {
                    @Suppress("UNCHECKED_CAST")
                    return SafetyHomeViewModel(application) as T
                }
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }
}
