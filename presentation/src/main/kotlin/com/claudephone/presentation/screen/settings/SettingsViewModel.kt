package com.claudephone.presentation.screen.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.claudephone.core.model.ApiConfig
import com.claudephone.domain.repository.ApiConfigRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val apiConfigRepo: ApiConfigRepository
) : ViewModel() {

    val apiConfig: StateFlow<ApiConfig> = apiConfigRepo.getApiConfig()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ApiConfig()
        )

    fun saveApiConfig(config: ApiConfig) {
        viewModelScope.launch {
            apiConfigRepo.updateApiConfig(config)
        }
    }
}
