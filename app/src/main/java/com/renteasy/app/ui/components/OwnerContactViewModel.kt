package com.renteasy.app.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.domain.repository.OwnerContactRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OwnerContactViewModel @Inject constructor(
    private val repository: OwnerContactRepository
) : ViewModel() {

    private val _ownerPhone = MutableStateFlow<String?>(null)
    val ownerPhone: StateFlow<String?> = _ownerPhone.asStateFlow()

    private var loadJob: Job? = null
    private var loadedOwnerId: String? = null

    fun load(ownerId: String, isAuthenticated: Boolean) {
        loadJob?.cancel()

        if (!isAuthenticated || ownerId.isBlank()) {
            loadedOwnerId = null
            _ownerPhone.value = null
            return
        }

        // Clear the previous owner's number immediately so a stale value can
        // never be shown or dialled while the new lookup is in flight.
        loadedOwnerId = ownerId
        _ownerPhone.value = null

        loadJob = viewModelScope.launch {
            val phone = repository.getOwnerPhone(ownerId).getOrNull()
            if (loadedOwnerId == ownerId) {
                _ownerPhone.value = phone
            }
        }
    }
}
